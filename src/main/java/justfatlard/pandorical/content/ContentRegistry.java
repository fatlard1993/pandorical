package justfatlard.pandorical.content;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import justfatlard.pandorical.Pandorical;
import justfatlard.pandorical.api.BlockRegistration;
import justfatlard.pandorical.api.ContentApi;
import justfatlard.pandorical.api.EntityRegistration;
import justfatlard.pandorical.api.ItemRegistration;
import justfatlard.pandorical.api.VanillaItemOverride;
import justfatlard.pandorical.protocol.BlockShapeTable;
import justfatlard.pandorical.protocol.ContentChunks;
import justfatlard.pandorical.protocol.StatePropertySpec;
import justfatlard.pandorical.protocol.SyncAssetsConfigS2C;
import justfatlard.pandorical.protocol.SyncAssetsS2C;
import justfatlard.pandorical.protocol.SyncContentS2C;
import justfatlard.pandorical.protocol.SyncContentV2S2C;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import justfatlard.pandorical.rail.RailCollision;
import net.fabricmc.api.EnvType;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.sounds.BlockSoundSet;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.GZIPOutputStream;

import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
public class ContentRegistry implements ContentApi {
    private final Map<String, RegisteredBlock> blocks = new LinkedHashMap<>();
    private final Map<String, RegisteredItem> items = new LinkedHashMap<>();
    private final Map<String, byte[]> assets = new ConcurrentHashMap<>();
    /** The namespaces under assets/ that hold at least one asset, kept as each asset arrives. */
    private final Set<String> assetNamespaces = ConcurrentHashMap.newKeySet();

    private final Map<String, String> vanillaAssetOwners = new ConcurrentHashMap<>();
    /** Each mod's own copy of a vanilla lang file, by path then mod, merged into the one served. */
    private final Map<String, Map<String, byte[]>> vanillaLangContributions = new ConcurrentHashMap<>();
    private volatile List<SyncAssetsS2C> cachedAssetChunks = null;
    private volatile ConfigAssets cachedConfigAssets = null;
    /** Every login sends the same entries: built once, and again after a block registers or tags reload. */
    private volatile List<SyncContentS2C.BlockEntry> cachedBlockEntries = null;
    /** Moves on every asset change, so a build that raced one is not kept. */
    private final java.util.concurrent.atomic.AtomicLong assetGeneration = new java.util.concurrent.atomic.AtomicLong();
    /** Namespaces whose jars were walked for assets: a jar has the same files on the second walk. */
    private final Set<String> scannedNamespaces = ConcurrentHashMap.newKeySet();

    private final Map<String, VanillaItemOverride> vanillaItemOverrides = new LinkedHashMap<>();

    /**
     * The namespaces whose content is synced to Pandorical clients. Fabric's registry sync still
     * covers them, so a client without Fabric is refused in configuration.
     */
    private static final Set<String> serverOnlyNamespaces = ConcurrentHashMap.newKeySet();

    public record RegisteredBlock(String id, BlockRegistration registration) {}
    public record RegisteredItem(String id, ItemRegistration registration) {}

    @Override
    public void registerBlock(String id, BlockRegistration registration) {
        blocks.put(id, new RegisteredBlock(id, registration));
        cachedBlockEntries = null;
        cachedBlockSounds = null;
        trackNamespace(id);
        Pandorical.LOGGER.info("Registered custom block: {}", id);
    }

    @Override
    public void registerItem(String id, ItemRegistration registration) {
        items.put(id, new RegisteredItem(id, registration));
        trackNamespace(id);
        Pandorical.LOGGER.info("Registered custom item: {}", id);
    }

    @Override
    public void registerEntity(net.minecraft.world.entity.EntityType<?> type, EntityRegistration registration) {
        justfatlard.pandorical.entitykind.EntityKinds.register(type, registration);
        trackNamespace(net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(type).toString());
    }

    private void trackNamespace(String id) {
        int colonIndex = id.indexOf(':');
        if (colonIndex > 0) {
            String namespace = id.substring(0, colonIndex);
            if (!namespace.equals("minecraft")) {
                serverOnlyNamespaces.add(namespace);
                Pandorical.LOGGER.debug("Tracking server-only namespace: {}", namespace);
            }
        }
    }

    @Override
    public void registerAsset(String path, byte[] data) {
        // Rescans put the same bytes back constantly; only a real change re-gzips.
        if (path.startsWith("assets/")) {
            int end = path.indexOf('/', "assets/".length());
            if (end > 0) assetNamespaces.add(path.substring("assets/".length(), end));
        }
        if (Arrays.equals(assets.put(path, data), data)) return;
        assetGeneration.incrementAndGet();
        cachedAssetChunks = null;
        cachedConfigAssets = null;
    }

    @Override
    public Optional<byte[]> asset(String path) {
        byte[] data = assets.get(path);
        return data == null ? Optional.empty() : Optional.of(data.clone());
    }

    private boolean solidRails;

    @Override
    public void solidRails() {
        solidRails = true;
        RailCollision.setSolid(true);
        Pandorical.LOGGER.info("Rails are solid for players");
    }

    public boolean railsSolid() {
        return solidRails;
    }

    public void registerServerOnlyNamespace(String namespace) {
        if (!namespace.equals("minecraft")) {
            serverOnlyNamespaces.add(namespace);
            Pandorical.LOGGER.info("Registered server-only namespace: {}", namespace);
        }
    }

    public static boolean isServerOnlyNamespace(String namespace) {
        return serverOnlyNamespaces.contains(namespace);
    }

    public static boolean hasServerOnlyNamespaces() {
        return !serverOnlyNamespaces.isEmpty();
    }

    // A view of a concurrent set, so caching it is safe.
    private static volatile Set<String> cachedUnmodifiableView = null;

    public static Set<String> getServerOnlyNamespaces() {
        Set<String> cached = cachedUnmodifiableView;
        if (cached == null) {
            cached = Collections.unmodifiableSet(serverOnlyNamespaces);
            cachedUnmodifiableView = cached;
        }
        return cached;
    }

    @Override
    public void registerModAssets(String modId) {
        if (!modId.equals("minecraft")) {
            serverOnlyNamespaces.add(modId);
            Pandorical.LOGGER.debug("Tracking server-only namespace from mod assets: {}", modId);
        }

        try {
            var modContainer = FabricLoader.getInstance()
                .getModContainer(modId);
            if (modContainer.isEmpty()) {
                Pandorical.LOGGER.warn("Mod '{}' not found — cannot register assets", modId);
                return;
            }

            var rootPaths = modContainer.get().getRootPaths();
            for (var root : rootPaths) {
                // Also assets/minecraft/: armour layers and villager profession skins resolve to
                // vanilla-namespace paths.
                for (String namespace : new String[] {modId, "minecraft"}) {
                    if (namespace.equals("minecraft") && modId.equals("minecraft")) continue;

                    var assetsDir = root.resolve("assets").resolve(namespace);
                    if (!Files.exists(assetsDir)) continue;

                    try (var walk = Files.walk(assetsDir)) {
                        walk.filter(Files::isRegularFile).forEach(file -> {
                            try {
                                String relativePath = "assets/" + namespace + "/"
                                    + assetsDir.relativize(file).toString();
                                byte[] data = Files.readAllBytes(file);

                                // A lang file in the vanilla namespace is the only one that beats
                                // vanilla's own text, and several mods rename things there, so
                                // their copies merge instead of the last one wiping the rest.
                                if (namespace.equals("minecraft") && isLangFile(relativePath)) {
                                    contributeVanillaLang(relativePath, modId, data);
                                    return;
                                }

                                // Warn only on another mod's claim: this reruns on every
                                // registration, so a mod meets its own files constantly.
                                if (namespace.equals("minecraft")) {
                                    String previous = vanillaAssetOwners.put(relativePath, modId);
                                    if (previous != null && !previous.equals(modId)) {
                                        Pandorical.LOGGER.warn(
                                            "[pandorical] '{}' overwrites a vanilla asset '{}'"
                                            + " already registered: {}", modId, previous, relativePath);
                                    }
                                }
                                registerAsset(relativePath, data);
                            } catch (IOException e) {
                                Pandorical.LOGGER.warn("Failed to read asset file {}: {}", file, e.getMessage());
                            }
                        });
                    }
                }
            }

            Pandorical.LOGGER.info("Registered assets for mod '{}' ({} total assets now)", modId, assets.size());
        } catch (Exception e) {
            Pandorical.LOGGER.warn("Failed to scan assets for mod {}: {}", modId, e.getMessage());
        }
    }

    private static boolean isLangFile(String path) {
        return path.startsWith("assets/minecraft/lang/") && path.endsWith(".json");
    }

    /**
     * Serve the union of every mod's copy of one vanilla lang file. Keys two mods both set keep the
     * later mod's text, with a warning naming both, the same rule a whole-file clash follows.
     */
    private synchronized void contributeVanillaLang(String path, String modId, byte[] data) {
        var byMod = vanillaLangContributions.computeIfAbsent(path, p -> new LinkedHashMap<>());
        byMod.put(modId, data);

        var merged = new JsonObject();
        var setBy = new HashMap<String, String>();
        for (var contribution : byMod.entrySet()) {
            JsonObject entries;
            try {
                entries = JsonParser.parseString(
                    new String(contribution.getValue(), StandardCharsets.UTF_8)).getAsJsonObject();
            } catch (RuntimeException e) {
                Pandorical.LOGGER.warn("[pandorical] '{}' ships an unreadable {}: {}",
                    contribution.getKey(), path, e.getMessage());
                continue;
            }
            for (var entry : entries.entrySet()) {
                String previous = setBy.put(entry.getKey(), contribution.getKey());
                if (previous != null && !previous.equals(contribution.getKey())
                        && !merged.get(entry.getKey()).equals(entry.getValue())) {
                    Pandorical.LOGGER.warn("[pandorical] '{}' overwrites '{}' from '{}' in {}",
                        contribution.getKey(), entry.getKey(), previous, path);
                }
                merged.add(entry.getKey(), entry.getValue());
            }
        }
        registerAsset(path, merged.toString().getBytes(StandardCharsets.UTF_8));
    }

    @Override
    public void overrideVanillaItem(String vanillaItemId, VanillaItemOverride override) {
        if (vanillaItemId == null || !vanillaItemId.contains(":")) {
            Pandorical.LOGGER.warn("Invalid vanilla item ID (must be namespace:path): {}", vanillaItemId);
            return;
        }
        vanillaItemOverrides.put(vanillaItemId, override);
        applyVanillaItemOverrideAssets(vanillaItemId, override);
        Pandorical.LOGGER.info("Registered vanilla item override: {}", vanillaItemId);
    }

    /**
     * Lang and textures go in the pandorical namespace: assets/minecraft/lang/en_us.json could be
     * shadowed by the vanilla pack. Only the items/ redirect must live in the item's namespace.
     */
    private void applyVanillaItemOverrideAssets(String vanillaItemId, VanillaItemOverride override) {
        String[] parts = vanillaItemId.split(":", 2);
        String namespace = parts[0];
        String itemName = parts[1];
        String flatKey = namespace + "_" + itemName.replace('/', '_');

        if (override.hasTexture()) {
            registerAsset("assets/pandorical/textures/item/" + flatKey + ".png",
                override.getTextureData());

            String autoModel = "{\n  \"parent\": \"minecraft:item/generated\",\n  \"textures\": {\n    \"layer0\": \""
                + escapeJson("pandorical:item/" + flatKey) + "\"\n  }\n}\n";
            registerAsset("assets/pandorical/models/item/" + flatKey + ".json",
                autoModel.getBytes(StandardCharsets.UTF_8));

            if (!override.hasModel()) {
                String itemsJson = "{\n  \"model\": {\n    \"type\": \"minecraft:model\",\n    \"model\": \""
                    + escapeJson("pandorical:item/" + flatKey) + "\"\n  }\n}\n";
                registerAsset("assets/" + namespace + "/items/" + itemName + ".json",
                    itemsJson.getBytes(StandardCharsets.UTF_8));
            }
        }

        if (override.hasModel()) {
            String json = "{\n  \"model\": {\n    \"type\": \"minecraft:model\",\n    \"model\": \""
                + escapeJson(override.getModelPath()) + "\"\n  }\n}\n";
            registerAsset("assets/" + namespace + "/items/" + itemName + ".json",
                json.getBytes(StandardCharsets.UTF_8));
        }

        if (override.hasName()) {
            rebuildVanillaLangFile();
        }
    }

    // registerAsset on one path overwrites, so every lang contributor goes through
    // rebuildVanillaLangFile.
    private final Map<String, String> extraLangEntries = new LinkedHashMap<>();

    public void addLangEntries(Map<String, String> entries) {
        extraLangEntries.putAll(entries);
        rebuildVanillaLangFile();
    }

    private void rebuildVanillaLangFile() {
        Map<String, String> entries = new LinkedHashMap<>();
        for (var e : vanillaItemOverrides.entrySet()) {
            if (!e.getValue().hasName()) continue;
            String[] parts = e.getKey().split(":", 2);
            String langKey = "item." + parts[0] + "." + parts[1].replace('/', '.');
            entries.put(langKey, e.getValue().getDisplayName());
        }
        entries.putAll(extraLangEntries);
        if (entries.isEmpty()) return;

        StringBuilder sb = new StringBuilder("{\n");
        var iter = entries.entrySet().iterator();
        while (iter.hasNext()) {
            var entry = iter.next();
            sb.append("  \"").append(escapeJson(entry.getKey()))
              .append("\": \"").append(escapeJson(entry.getValue())).append("\"");
            if (iter.hasNext()) sb.append(",");
            sb.append("\n");
        }
        sb.append("}");
        registerAsset("assets/pandorical/lang/en_us.json",
            sb.toString().getBytes(StandardCharsets.UTF_8));
    }

    private static String escapeJson(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    public boolean hasContent() {
        if (!blocks.isEmpty() || !items.isEmpty()) return true;
        if (!vanillaItemOverrides.isEmpty()) return true;
        if (!assets.isEmpty()) return true;
        return hasServerOnlyNamespaces();
    }

    /** The play-phase fallback of PandoricalSyncTask; sends nothing without blocks or items. */
    public void syncContentTo(ServerPlayer player) {
        List<SyncContentS2C.BlockEntry> blockEntries = buildBlockEntries();
        List<SyncContentS2C.ItemEntry> itemEntries = buildItemEntries();

        if (blockEntries.isEmpty() && itemEntries.isEmpty()) return;

        int assetChunkCount = 0;
        if (!assets.isEmpty()) {
            try {
                List<SyncAssetsS2C> chunks = cachedAssetChunks;
                if (chunks == null) {
                    chunks = buildAssetChunks();
                    cachedAssetChunks = chunks;
                }
                assetChunkCount = chunks.size();
            } catch (IOException e) {
                Pandorical.LOGGER.error("Failed to build asset chunks for {}: {}", player.getName().getString(), e.getMessage());
            }
        }

        var whole = new SyncContentS2C(blockEntries, itemEntries, assetChunkCount,
            buildEntityTypeEntries(), buildBlockEntityTypeEntries(), buildVillagerProfessionEntries(),
            buildPoiTypeEntries(), buildMenuTypeEntries(), buildRecipeBookCategoryEntries(), solidRails);
        for (CustomPacketPayload packet : playPhasePackets(whole,
                ServerPlayNetworking.canSend(player, SyncContentV2S2C.TYPE))) {
            ServerPlayNetworking.send(player, packet);
        }

        if (assetChunkCount > 0) {
            sendAssets(player);
        }
    }

    /**
     * What the play-phase fallback sends: packed chunks that each fit one payload, to a client that
     * reads them; the whole sync in one per-state payload to an older one, which past the payload
     * limit reaches it as nothing.
     */
    public static List<CustomPacketPayload> playPhasePackets(SyncContentS2C whole, boolean chunked) {
        if (!chunked) return List.of(whole);
        return List.copyOf(ContentChunks.forPlay(whole));
    }

    private static final int CHUNK_SIZE = 900_000;

    private void sendAssets(ServerPlayer player) {
        try {
            List<SyncAssetsS2C> chunks = cachedAssetChunks;
            if (chunks == null) {
                chunks = buildAssetChunks();
                cachedAssetChunks = chunks;
            }

            for (SyncAssetsS2C chunk : chunks) {
                ServerPlayNetworking.send(player, chunk);
            }

            Pandorical.LOGGER.debug("Sent {} asset chunks to {}",
                chunks.size(), player.getName().getString());
        } catch (IOException e) {
            Pandorical.LOGGER.error("Failed to send assets to {}: {}", player.getName().getString(), e.getMessage());
        }
    }

    private List<SyncAssetsS2C> buildAssetChunks() throws IOException {
        // Wire format: [pathUTF][dataLen][data] repeated, then gzipped and chunked
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        DataOutputStream dos = new DataOutputStream(baos);

        // Sorted, so the cache hash depends only on content.
        for (var entry : new java.util.TreeMap<>(assets).entrySet()) {
            dos.writeUTF(entry.getKey());
            dos.writeInt(entry.getValue().length);
            dos.write(entry.getValue());
        }
        dos.flush();

        byte[] raw = baos.toByteArray();

        ByteArrayOutputStream gzipBaos = new ByteArrayOutputStream();
        try (GZIPOutputStream gzos = new GZIPOutputStream(gzipBaos)) {
            gzos.write(raw);
        }
        byte[] compressed = gzipBaos.toByteArray();

        int totalChunks = (compressed.length + CHUNK_SIZE - 1) / CHUNK_SIZE;
        List<SyncAssetsS2C> chunks = new ArrayList<>(totalChunks);

        for (int i = 0; i < totalChunks; i++) {
            int offset = i * CHUNK_SIZE;
            int len = Math.min(CHUNK_SIZE, compressed.length - offset);
            byte[] chunk = new byte[len];
            System.arraycopy(compressed, offset, chunk, 0, len);
            chunks.add(new SyncAssetsS2C(i, totalChunks, chunk));
        }

        return chunks;
    }

    private volatile boolean reportedInferredBlocks = false;
    private volatile boolean reportedUnsyncedNamespaces = false;

    private void reportUnsyncedNamespaces() {
        if (reportedUnsyncedNamespaces) return;
        reportedUnsyncedNamespaces = true;

        Map<String, Integer> counts = new LinkedHashMap<>();
        countUntracked(BuiltInRegistries.BLOCK, counts);
        countUntracked(BuiltInRegistries.ITEM, counts);
        if (counts.isEmpty()) return;

        boolean dedicated = FabricLoader.getInstance()
            .getEnvironmentType() == EnvType.SERVER;
        Pandorical.LOGGER.warn(
            "{} namespace(s) own registry entries but are not registered with Pandorical: {}. "
                + "Their blocks/items sync to Pandorical clients only if the client has that mod installed too. "
                + "{}",
            counts.size(), counts,
            dedicated
                ? "Unexpected on a dedicated server, where every loaded mod is auto-registered."
                : "This host does not auto-register namespaces, so a server-only mod here must call "
                    + "PandoricalApi.content().registerServerOnlyNamespace(...) or registerBlock/registerItem.");
    }

    private static void countUntracked(Registry<?> registry, Map<String, Integer> counts) {
        for (var entry : registry.entrySet()) {
            String namespace = entry.getKey().identifier().getNamespace();
            if (namespace.equals("minecraft") || isServerOnlyNamespace(namespace)) continue;
            if (FabricLoader.getInstance().getModContainer(namespace).isEmpty()) continue;
            counts.merge(namespace, 1, Integer::sum);
        }
    }

    /**
     * The play-phase fallback's size for this content, both layouts, measured by encoding it: the
     * per-state one is what a client too old for the chunked fallback is sent in one payload.
     */
    private static boolean loggedContentScale = false;

    private static void logContentScale(List<SyncContentS2C.BlockEntry> entries) {
        if (loggedContentScale) return;
        loggedContentScale = true;

        int states = 0;
        long perState = 0;
        long shapeBytes = 0;
        Map<String, Long> weights = new HashMap<>();
        for (SyncContentS2C.BlockEntry entry : entries) {
            states += entry.stateIds().size();
            long bytes = ContentChunks.encodedSize(SyncContentS2C.BlockEntry.STREAM_CODEC, entry);
            perState += bytes;
            shapeBytes += entry.shapes().perStateByteCount();
            weights.put(entry.id() + " (" + entry.stateIds().size() + " states)", bytes);
        }
        StringBuilder heaviest = new StringBuilder();
        weights.entrySet().stream().sorted(Map.Entry.<String, Long>comparingByValue().reversed()).limit(3)
            .forEach(weight -> heaviest.append(heaviest.isEmpty() ? "" : ", ")
                .append(weight.getKey()).append(' ').append(weight.getValue() / 1024).append(" KB"));

        List<SyncContentV2S2C> chunks = ContentChunks.forPlay(new SyncContentS2C(entries, List.of(), 0,
            List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), false));
        long packed = 0;
        long largestChunk = 0;
        for (SyncContentV2S2C chunk : chunks) {
            long bytes = ContentChunks.encodedSize(SyncContentV2S2C.STREAM_CODEC, chunk);
            packed += bytes;
            largestChunk = Math.max(largestChunk, bytes);
        }

        Pandorical.LOGGER.info("Content sync: {} blocks, {} block states. Play-phase fallback: {} KB packed in {}"
                + " chunk(s) of at most {} KB; {} KB as one per-state payload for older clients, {} KB of it"
                + " shape boxes (heaviest: {})",
            entries.size(), states, packed / 1024, chunks.size(), largestChunk / 1024, perState / 1024,
            shapeBytes / 1024, heaviest);

        if (largestChunk > ContentChunks.PLAY_PAYLOAD_LIMIT) {
            Pandorical.LOGGER.warn("One block's content is {} KB packed, over the {} KB play-phase payload limit;"
                + " a client that falls back to the play-phase sync gets no content at all.",
                largestChunk / 1024, ContentChunks.PLAY_PAYLOAD_LIMIT / 1024);
        } else if (perState > ContentChunks.PLAY_PAYLOAD_LIMIT) {
            Pandorical.LOGGER.info("A client whose Pandorical predates the chunked play-phase sync, and falls back"
                + " to the play phase, gets no content: {} KB is over the {} KB payload limit.",
                perState / 1024, ContentChunks.PLAY_PAYLOAD_LIMIT / 1024);
        }
    }

    /** Block tags decide which entries climb, so a data pack reload has them built again. */
    public void forgetBlockEntries() {
        cachedBlockEntries = null;
        cachedBlockSounds = null;
    }

    public List<SyncContentS2C.BlockEntry> buildBlockEntries() {
        List<SyncContentS2C.BlockEntry> cached = cachedBlockEntries;
        if (cached != null) return cached;
        List<SyncContentS2C.BlockEntry> built = List.copyOf(collectBlockEntries());
        cachedBlockEntries = built;
        return built;
    }

    private List<SyncContentS2C.BlockEntry> collectBlockEntries() {
        List<SyncContentS2C.BlockEntry> blockEntries = new ArrayList<>();
        List<String> inferred = new ArrayList<>();
        for (var entry : BuiltInRegistries.BLOCK.entrySet()) {
            String namespace = entry.getKey().identifier().getNamespace();
            String id = entry.getKey().identifier().toString();

            // A mod can also claim a vanilla block by id, to make it interactive; the client keeps
            // its own block and takes only the flags.
            if (!isServerOnlyNamespace(namespace) && !blocks.containsKey(id)) continue;

            var block = entry.getValue();
            List<Integer> stateIds = new ArrayList<>();
            List<String> stateProps = new ArrayList<>();
            for (var prop : block.getStateDefinition().getProperties()) {
                stateProps.add(StatePropertySpec.encode(prop));
            }
            for (var state : block.getStateDefinition().getPossibleStates()) {
                stateIds.add(Block.BLOCK_STATE_REGISTRY.getId(state));
            }
            String baseBlockId = "";
            String modelId = "";
            boolean interactive = false;
            float destroyTime = BlockRegistration.INHERIT;
            int requiresCorrectTool = BlockRegistration.INHERIT_FLAG;
            var registered = blocks.get(id);
            if (registered != null) {
                baseBlockId = registered.registration().getBaseBlockId();
                modelId = registered.registration().getModelId();
                interactive = registered.registration().isInteractive();
                destroyTime = registered.registration().getDestroyTime();
                requiresCorrectTool = registered.registration().getRequiresCorrectTool();
            }

            // Unset mining values come from the real block, which the server times the dig by;
            // the client predicts from what it is sent.
            var real = block.defaultBlockState();
            if (destroyTime == BlockRegistration.INHERIT) {
                // An unbreakable block's -1 reads as "inherit" on the wire.
                destroyTime = real.getDestroySpeed(EmptyBlockGetter.INSTANCE,
                    BlockPos.ZERO);
            }
            if (requiresCorrectTool == BlockRegistration.INHERIT_FLAG) {
                requiresCorrectTool = real.requiresCorrectToolForDrops() ? 1 : 0;
            }

            // An unregistered block's base is inferred from its sound and may not share its state
            // properties, so these are named in a warning.
            if (baseBlockId.isEmpty()) {
                baseBlockId = inferBaseBlockId(block);
                inferred.add(id);
            }

            BlockShapeTable shapes = shapeTableOf(block);
            byte[] lightData = serializeBlockLight(block);

            // No vanilla climbable varies climbability by state.
            boolean climbable = block.defaultBlockState().is(BlockTags.CLIMBABLE);

            blockEntries.add(new SyncContentS2C.BlockEntry(
                id, baseBlockId, stateProps, modelId, stateIds, shapes, lightData, climbable, interactive,
                destroyTime, requiresCorrectTool));
        }

        reportUnsyncedNamespaces();

        if (!inferred.isEmpty() && !reportedInferredBlocks) {
            reportedInferredBlocks = true;
            int shown = Math.min(inferred.size(), 12);
            Pandorical.LOGGER.warn(
                "{} synced block(s) were never registered through PandoricalApi.content().registerBlock(...); "
                    + "their client-side base block is inferred from sound alone: {}{}",
                inferred.size(), inferred.subList(0, shown),
                inferred.size() > shown ? " (+" + (inferred.size() - shown) + " more)" : "");
        }

        logContentScale(blockEntries);
        return blockEntries;
    }

    private static byte[] serializeBlockLight(Block block) {
        var states = block.getStateDefinition().getPossibleStates();
        byte[] light = new byte[states.size()];
        for (int i = 0; i < light.length; i++) {
            light[i] = (byte) states.get(i).getLightEmission();
        }
        return light;
    }

    private static BlockShapeTable shapeTableOf(Block block) {
        try {
            var emptyGetter = EmptyBlockGetter.INSTANCE;
            var origin = BlockPos.ZERO;
            var ctx = CollisionContext.empty();
            var table = new BlockShapeTable.Builder();
            for (var state : block.getStateDefinition().getPossibleStates()) {
                table.add(shapeOf(state.getShape(emptyGetter, origin, ctx)),
                    shapeOf(state.getCollisionShape(emptyGetter, origin, ctx)));
            }
            return table.build();
        } catch (Exception e) {
            Pandorical.LOGGER.warn("Failed to read shapes for {}: {}", block, e.getMessage());
            return BlockShapeTable.NONE;
        }
    }

    private static BlockShapeTable.Shape shapeOf(VoxelShape shape) {
        var boxes = shape.toAabbs();
        if (boxes.isEmpty()) return BlockShapeTable.Shape.EMPTY;
        float[] out = new float[boxes.size() * 6];
        int i = 0;
        for (var box : boxes) {
            out[i++] = (float) box.minX;
            out[i++] = (float) box.minY;
            out[i++] = (float) box.minZ;
            out[i++] = (float) box.maxX;
            out[i++] = (float) box.maxY;
            out[i++] = (float) box.maxZ;
        }
        return new BlockShapeTable.Shape(out);
    }

    public List<SyncContentS2C.ItemEntry> buildItemEntries() {
        List<SyncContentS2C.ItemEntry> itemEntries = new ArrayList<>();
        for (var entry : BuiltInRegistries.ITEM.entrySet()) {
            String namespace = entry.getKey().identifier().getNamespace();
            if (!isServerOnlyNamespace(namespace)) continue;

            var item = entry.getValue();
            String id = entry.getKey().identifier().toString();
            var registered = items.get(id);
            String modelId = registered != null ? registered.registration().getModelId() : "";
            boolean glint = registered != null && registered.registration().hasGlint();

            int maxStack = item.getDefaultMaxStackSize();
            Integer maxDamageObj = item.components().get(DataComponents.MAX_DAMAGE);
            int maxDamage = maxDamageObj != null ? maxDamageObj : 0;

            String equipSlot = "";
            var equippable = item.components().get(DataComponents.EQUIPPABLE);
            if (equippable != null) {
                equipSlot = equippable.slot().getName();
                // Without the asset id the client has no armour model and draws the item's sprite.
                var asset = equippable.assetId();
                if (asset.isPresent()) {
                    equipSlot = equipSlot + "|" + asset.get().identifier();
                }
            }

            String declaredTool = registered != null ? registered.registration().getToolSpec() : "";
            String toolType = declaredTool.isEmpty() ? inferToolType(item) : declaredTool;

            itemEntries.add(new SyncContentS2C.ItemEntry(
                id, modelId, maxStack, maxDamage, glint, equipSlot, toolType, foodSpec(item)));
        }
        return itemEntries;
    }

    /** "" for anything inedible. Without it the client's stand-in has no food component. */
    private static String foodSpec(Item item) {
        var food = item.components().get(DataComponents.FOOD);
        if (food == null) return "";

        var consumable = item.components().get(DataComponents.CONSUMABLE);
        float seconds = consumable != null ? consumable.consumeSeconds() : 1.6F;

        return String.join("|", String.valueOf(food.nutrition()),
            String.valueOf(food.saturation()), String.valueOf(food.canAlwaysEat()),
            String.valueOf(seconds));
    }

    private static String inferToolType(Item item) {
        var tool = item.components().get(DataComponents.TOOL);
        if (tool != null) return "tool";
        return "";
    }

    public void autoScanAllModAssets() {
        for (String namespace : serverOnlyNamespaces) {
            if (!scannedNamespaces.add(namespace)) continue;
            if (assetNamespaces.contains(namespace)) continue;

            var modContainer = FabricLoader.getInstance().getModContainer(namespace);
            if (modContainer.isEmpty()) continue;

            registerModAssets(namespace);
        }
    }

    /** The config-phase assets, chunked, and the SHA-256 of what they unpack to. */
    public record ConfigAssets(String sha256, List<SyncAssetsConfigS2C> chunks) {
        public static final ConfigAssets NONE = new ConfigAssets("", List.of());
    }

    /** Built once and kept until an asset changes: every join sends the same bytes. */
    public synchronized ConfigAssets buildConfigAssets() throws IOException {
        autoScanAllModAssets();
        ConfigAssets cached = cachedConfigAssets;
        if (cached != null) return cached;
        if (assets.isEmpty()) return ConfigAssets.NONE;
        long generation = assetGeneration.get();

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        DataOutputStream dos = new DataOutputStream(baos);

        // Sorted, so the cache hash depends only on content.
        for (var entry : new java.util.TreeMap<>(assets).entrySet()) {
            dos.writeUTF(entry.getKey());
            dos.writeInt(entry.getValue().length);
            dos.write(entry.getValue());
        }
        dos.flush();

        byte[] raw = baos.toByteArray();

        ByteArrayOutputStream gzipBaos = new ByteArrayOutputStream();
        try (GZIPOutputStream gzos = new GZIPOutputStream(gzipBaos)) {
            gzos.write(raw);
        }
        byte[] compressed = gzipBaos.toByteArray();

        int totalChunks = (compressed.length + CHUNK_SIZE - 1) / CHUNK_SIZE;
        List<SyncAssetsConfigS2C> chunks = new ArrayList<>(totalChunks);

        for (int i = 0; i < totalChunks; i++) {
            int offset = i * CHUNK_SIZE;
            int len = Math.min(CHUNK_SIZE, compressed.length - offset);
            byte[] chunk = new byte[len];
            System.arraycopy(compressed, offset, chunk, 0, len);
            chunks.add(new SyncAssetsConfigS2C(i, totalChunks, chunk));
        }

        ConfigAssets built = new ConfigAssets(sha256(raw), chunks);
        if (assetGeneration.get() == generation) cachedConfigAssets = built;
        return built;
    }

    private static String sha256(byte[] bytes) {
        try {
            return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException("every Java has SHA-256", e);
        }
    }

    private List<String> scanRegistry(Registry<?> registry) {
        List<String> result = new ArrayList<>();
        for (var entry : registry.entrySet()) {
            String namespace = entry.getKey().identifier().getNamespace();
            if (!isServerOnlyNamespace(namespace)) continue;
            result.add(entry.getKey().identifier().toString());
        }
        return result;
    }

    public List<String> buildEntityTypeEntries() {
        return scanRegistry(BuiltInRegistries.ENTITY_TYPE);
    }

    public List<String> buildBlockEntityTypeEntries() {
        return scanRegistry(BuiltInRegistries.BLOCK_ENTITY_TYPE);
    }

    public List<String> buildVillagerProfessionEntries() {
        return scanRegistry(BuiltInRegistries.VILLAGER_PROFESSION);
    }

    public List<String> buildPoiTypeEntries() {
        return scanRegistry(BuiltInRegistries.POINT_OF_INTEREST_TYPE);
    }

    public List<String> buildMenuTypeEntries() {
        return scanRegistry(BuiltInRegistries.MENU);
    }

    public List<String> buildRecipeBookCategoryEntries() {
        return scanRegistry(BuiltInRegistries.RECIPE_BOOK_CATEGORY);
    }

    private static String inferBaseBlockId(Block block) {
        // The client works out the block's type from its state properties; the base gives sounds.
        var sound = block.defaultBlockState().getSounds().orElse(null);
        return inferBaseBlockFromSound(sound);
    }

    /**
     * A vanilla block that sounds of each set, picked for being plain: a full block where there is
     * one, so the stand-in built from it has no behaviour the real block lacks. Every entry is checked
     * against the block's own set by a gametest, so a set vanilla moves to another block shows up
     * there rather than as a block that sounds of the wrong thing.
     */
    private static final Map<ResourceKey<BlockSoundSet>, String> BASE_BY_SOUND = Map.ofEntries(
        Map.entry(BlockSoundSets.GRASS, "minecraft:grass_block"),
        Map.entry(BlockSoundSets.GRAVEL, "minecraft:gravel"),
        Map.entry(BlockSoundSets.WOOD, "minecraft:oak_planks"),
        Map.entry(BlockSoundSets.CHERRY_WOOD, "minecraft:cherry_planks"),
        Map.entry(BlockSoundSets.BAMBOO_WOOD, "minecraft:bamboo_planks"),
        Map.entry(BlockSoundSets.NETHER_WOOD, "minecraft:crimson_planks"),
        Map.entry(BlockSoundSets.STEM, "minecraft:crimson_stem"),
        Map.entry(BlockSoundSets.STONE, "minecraft:stone"),
        // Iron blocks sound IRON since 26.x; METAL is gold's and the like.
        Map.entry(BlockSoundSets.METAL, "minecraft:gold_block"),
        Map.entry(BlockSoundSets.IRON, "minecraft:iron_block"),
        Map.entry(BlockSoundSets.GLASS, "minecraft:glass"),
        Map.entry(BlockSoundSets.SAND, "minecraft:sand"),
        Map.entry(BlockSoundSets.WOOL, "minecraft:white_wool"),
        Map.entry(BlockSoundSets.SNOW, "minecraft:snow_block"),
        Map.entry(BlockSoundSets.COPPER, "minecraft:copper_block"),
        Map.entry(BlockSoundSets.CORAL_BLOCK, "minecraft:brain_coral_block"),
        Map.entry(BlockSoundSets.NETHER_BRICKS, "minecraft:nether_bricks"),
        Map.entry(BlockSoundSets.NYLIUM, "minecraft:crimson_nylium"),
        Map.entry(BlockSoundSets.NETHERRACK, "minecraft:netherrack"),
        Map.entry(BlockSoundSets.SOUL_SAND, "minecraft:soul_sand"),
        Map.entry(BlockSoundSets.SOUL_SOIL, "minecraft:soul_soil"),
        Map.entry(BlockSoundSets.BASALT, "minecraft:basalt"),
        Map.entry(BlockSoundSets.WART_BLOCK, "minecraft:nether_wart_block"),
        Map.entry(BlockSoundSets.BONE_BLOCK, "minecraft:bone_block"),
        Map.entry(BlockSoundSets.NETHERITE_BLOCK, "minecraft:netherite_block"),
        Map.entry(BlockSoundSets.ANCIENT_DEBRIS, "minecraft:ancient_debris"),
        Map.entry(BlockSoundSets.LODESTONE, "minecraft:lodestone"),
        Map.entry(BlockSoundSets.GILDED_BLACKSTONE, "minecraft:gilded_blackstone"),
        Map.entry(BlockSoundSets.SHROOMLIGHT, "minecraft:shroomlight"),
        Map.entry(BlockSoundSets.MOSS, "minecraft:moss_block"),
        Map.entry(BlockSoundSets.MUD, "minecraft:mud"),
        Map.entry(BlockSoundSets.MUD_BRICKS, "minecraft:mud_bricks"),
        Map.entry(BlockSoundSets.MUDDY_MANGROVE_ROOTS, "minecraft:muddy_mangrove_roots"),
        Map.entry(BlockSoundSets.ROOTED_DIRT, "minecraft:rooted_dirt"),
        Map.entry(BlockSoundSets.PACKED_MUD, "minecraft:packed_mud"),
        Map.entry(BlockSoundSets.DEEPSLATE, "minecraft:deepslate"),
        Map.entry(BlockSoundSets.DEEPSLATE_BRICKS, "minecraft:deepslate_bricks"),
        Map.entry(BlockSoundSets.DEEPSLATE_TILES, "minecraft:deepslate_tiles"),
        Map.entry(BlockSoundSets.POLISHED_DEEPSLATE, "minecraft:polished_deepslate"),
        Map.entry(BlockSoundSets.CALCITE, "minecraft:calcite"),
        Map.entry(BlockSoundSets.TUFF, "minecraft:tuff"),
        Map.entry(BlockSoundSets.TUFF_BRICKS, "minecraft:tuff_bricks"),
        Map.entry(BlockSoundSets.POLISHED_TUFF, "minecraft:polished_tuff"),
        Map.entry(BlockSoundSets.DRIPSTONE_BLOCK, "minecraft:dripstone_block"),
        Map.entry(BlockSoundSets.AMETHYST_BLOCK, "minecraft:amethyst_block"),
        Map.entry(BlockSoundSets.RESIN, "minecraft:resin_block"),
        Map.entry(BlockSoundSets.RESIN_BRICKS, "minecraft:resin_bricks"),
        Map.entry(BlockSoundSets.SLIME_BLOCK, "minecraft:slime_block"),
        Map.entry(BlockSoundSets.HONEY_BLOCK, "minecraft:honey_block"),
        Map.entry(BlockSoundSets.SPONGE, "minecraft:sponge"),
        Map.entry(BlockSoundSets.WET_SPONGE, "minecraft:wet_sponge"),
        Map.entry(BlockSoundSets.FROGLIGHT, "minecraft:ochre_froglight"),
        Map.entry(BlockSoundSets.SCULK, "minecraft:sculk"),
        Map.entry(BlockSoundSets.COPPER_BULB, "minecraft:copper_bulb"),
        Map.entry(BlockSoundSets.COPPER_GRATE, "minecraft:copper_grate"),
        Map.entry(BlockSoundSets.CROP, "minecraft:wheat"),
        Map.entry(BlockSoundSets.SWEET_BERRY_BUSH, "minecraft:sweet_berry_bush"),
        Map.entry(BlockSoundSets.VINE, "minecraft:vine"),
        Map.entry(BlockSoundSets.WEEPING_VINES, "minecraft:weeping_vines"),
        Map.entry(BlockSoundSets.CAVE_VINES, "minecraft:cave_vines"),
        Map.entry(BlockSoundSets.BAMBOO, "minecraft:bamboo"),
        Map.entry(BlockSoundSets.BAMBOO_SAPLING, "minecraft:bamboo_sapling"),
        Map.entry(BlockSoundSets.LADDER, "minecraft:ladder"),
        Map.entry(BlockSoundSets.SCAFFOLDING, "minecraft:scaffolding"),
        Map.entry(BlockSoundSets.LANTERN, "minecraft:lantern"),
        Map.entry(BlockSoundSets.CANDLE, "minecraft:candle"),
        Map.entry(BlockSoundSets.ANVIL, "minecraft:anvil"),
        Map.entry(BlockSoundSets.COBWEB, "minecraft:cobweb"),
        Map.entry(BlockSoundSets.POWDER_SNOW, "minecraft:powder_snow"),
        Map.entry(BlockSoundSets.AZALEA_LEAVES, "minecraft:azalea_leaves"),
        Map.entry(BlockSoundSets.CHERRY_LEAVES, "minecraft:cherry_leaves"),
        Map.entry(BlockSoundSets.MOSS_CARPET, "minecraft:moss_carpet"),
        Map.entry(BlockSoundSets.MANGROVE_ROOTS, "minecraft:mangrove_roots"),
        Map.entry(BlockSoundSets.HEAVY_CORE, "minecraft:heavy_core"));

    /** Sets with no entry above, filled lazily from the first plain vanilla block found to sound of each. */
    private static volatile Map<ResourceKey<BlockSoundSet>, String> foundBySound = null;

    /** The vanilla blocks named by {@link #BASE_BY_SOUND}, for a gametest to check against their sets. */
    public static Map<ResourceKey<BlockSoundSet>, String> namedBasesBySound() {
        return BASE_BY_SOUND;
    }

    public static String inferBaseBlockFromSound(ResourceKey<BlockSoundSet> sound) {
        if (sound == null) return "minecraft:stone";
        String named = BASE_BY_SOUND.get(sound);
        if (named != null) return named;
        Map<ResourceKey<BlockSoundSet>, String> found = foundBySound;
        if (found == null) foundBySound = found = findBasesBySound();
        return found.getOrDefault(sound, "minecraft:stone");
    }

    /** A plain full block of each set where vanilla has one, else the first vanilla block of it. */
    private static Map<ResourceKey<BlockSoundSet>, String> findBasesBySound() {
        Map<ResourceKey<BlockSoundSet>, String> plain = new HashMap<>();
        Map<ResourceKey<BlockSoundSet>, String> any = new HashMap<>();
        for (var entry : BuiltInRegistries.BLOCK.entrySet()) {
            var id = entry.getKey().identifier();
            if (!"minecraft".equals(id.getNamespace())) continue;
            var block = entry.getValue();
            var sound = block.defaultBlockState().getSounds().orElse(null);
            if (sound == null) continue;
            any.putIfAbsent(sound, id.toString());
            if (block.getClass() == Block.class) plain.putIfAbsent(sound, id.toString());
        }
        any.putAll(plain);
        return Map.copyOf(any);
    }

    /** The id the wire names a set by: "" for a block that makes no sound. */
    private static String soundId(Optional<ResourceKey<BlockSoundSet>> sound) {
        return sound.map(key -> key.identifier().toString()).orElse("");
    }

    private volatile List<justfatlard.pandorical.protocol.BlockSoundsConfigS2C.Entry> cachedBlockSounds = null;

    /**
     * The real sound sets of every synced block whose stand-in would sound otherwise, as a client is
     * sent them. A stand-in copies its base block's set, which differs from the real block's wherever
     * the base was picked for its shape or behaviour, and the client plays its own player's steps,
     * hits and breaks from the stand-in.
     */
    public List<justfatlard.pandorical.protocol.BlockSoundsConfigS2C.Entry> buildBlockSounds() {
        var cached = cachedBlockSounds;
        if (cached != null) return cached;
        List<justfatlard.pandorical.protocol.BlockSoundsConfigS2C.Entry> out = new ArrayList<>();
        for (SyncContentS2C.BlockEntry entry : buildBlockEntries()) {
            var built = blockSoundsOf(entry.id(), entry.baseBlockId());
            if (built != null) out.add(built);
        }
        cached = List.copyOf(out);
        cachedBlockSounds = cached;
        return cached;
    }

    private volatile List<String> cachedSkyThrough = null;

    /** Every synced block that lets the sky down through it where its stand-in, going by its outline, would not. */
    public List<String> skyThrough() {
        var cached = cachedSkyThrough;
        if (cached != null) return cached;
        List<String> out = new ArrayList<>();
        for (SyncContentS2C.BlockEntry entry : buildBlockEntries()) {
            Identifier id = Identifier.tryParse(entry.id());
            Block block = id == null ? null : BuiltInRegistries.BLOCK.getOptional(id).orElse(null);
            if (block != null && letsSkyThroughWhole(block)) out.add(entry.id());
        }
        cached = List.copyOf(out);
        cachedSkyThrough = cached;
        return cached;
    }

    private static boolean letsSkyThroughWhole(Block block) {
        boolean whole = false;
        for (var state : block.getStateDefinition().getPossibleStates()) {
            if (!state.getFluidState().isEmpty()) continue;
            if (!state.propagatesSkylightDown()) return false;
            whole |= Block.isShapeFullBlock(state.getShape(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, net.minecraft.core.BlockPos.ZERO));
        }
        return whole;
    }

    private static justfatlard.pandorical.protocol.BlockSoundsConfigS2C.Entry blockSoundsOf(String id, String baseBlockId) {
        Identifier blockId = Identifier.tryParse(id);
        if (blockId == null) return null;
        Block block = BuiltInRegistries.BLOCK.getOptional(blockId).orElse(null);
        if (block == null) return null;
        String base = baseSoundId(baseBlockId);

        List<String> sets = new ArrayList<>();
        List<Integer> perState = new ArrayList<>();
        boolean differs = false;
        for (var state : block.getStateDefinition().getPossibleStates()) {
            String sound = soundId(state.getSounds());
            if (!sound.equals(base)) differs = true;
            int at = sets.indexOf(sound);
            if (at < 0) {
                at = sets.size();
                sets.add(sound);
            }
            perState.add(at);
        }
        if (!differs) return null;
        if (sets.size() == 1) perState = List.of();
        return new justfatlard.pandorical.protocol.BlockSoundsConfigS2C.Entry(id, List.copyOf(sets), List.copyOf(perState));
    }

    /** What a stand-in built from this base sounds of, before anything is sent: its base's own set. */
    private static String baseSoundId(String baseBlockId) {
        Identifier baseId = Identifier.tryParse(baseBlockId);
        Block base = baseId == null ? null : BuiltInRegistries.BLOCK.getOptional(baseId).orElse(null);
        // A base the client cannot find leaves it with default settings, which make stone's sound.
        if (base == null) return soundId(Optional.of(BlockSoundSets.STONE));
        return soundId(base.defaultBlockState().getSounds());
    }

    /**
     * What a Pandorical client that lacks this block plays for its own player on each of its states,
     * in the block's state order: the real block's set where it is sent one, else the base block's.
     * Empty for a block that is not synced. For a mod's gametest to check its blocks sound the same
     * to the player on them as to everyone else.
     */
    public List<Optional<ResourceKey<BlockSoundSet>>> standInSounds(String id) {
        SyncContentS2C.BlockEntry synced = null;
        for (var entry : buildBlockEntries()) {
            if (entry.id().equals(id)) {
                synced = entry;
                break;
            }
        }
        if (synced == null) return List.of();
        Block block = BuiltInRegistries.BLOCK.getValue(Identifier.parse(id));
        int states = block.getStateDefinition().getPossibleStates().size();
        String base = baseSoundId(synced.baseBlockId());
        justfatlard.pandorical.protocol.BlockSoundsConfigS2C.Entry sent = null;
        for (var entry : buildBlockSounds()) {
            if (entry.block().equals(id)) {
                sent = entry;
                break;
            }
        }
        List<Optional<ResourceKey<BlockSoundSet>>> out = new ArrayList<>(states);
        for (int i = 0; i < states; i++) {
            String sound = sent != null ? sent.setOf(i) : base;
            if (sound == null) sound = base;
            out.add(sound.isEmpty() ? Optional.empty()
                : Optional.of(ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK_SOUND_SET, Identifier.parse(sound))));
        }
        return out;
    }

    public Map<String, RegisteredBlock> getBlocks() { return blocks; }
    public Map<String, RegisteredItem> getItems() { return items; }
}
