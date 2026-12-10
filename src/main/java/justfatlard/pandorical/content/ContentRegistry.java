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

    private static String inferBaseBlockFromSound(ResourceKey<BlockSoundSet> sound) {
        if (sound == BlockSoundSets.GRASS)   return "minecraft:grass_block";
        if (sound == BlockSoundSets.GRAVEL)  return "minecraft:gravel";
        if (sound == BlockSoundSets.WOOD)    return "minecraft:oak_planks";
        if (sound == BlockSoundSets.STONE)   return "minecraft:stone";
        if (sound == BlockSoundSets.METAL)   return "minecraft:iron_block";
        if (sound == BlockSoundSets.GLASS)   return "minecraft:glass";
        if (sound == BlockSoundSets.SAND)    return "minecraft:sand";
        if (sound == BlockSoundSets.WOOL)    return "minecraft:white_wool";
        if (sound == BlockSoundSets.SNOW)    return "minecraft:snow_block";
        if (sound == BlockSoundSets.COPPER)  return "minecraft:copper_block";
        if (sound == BlockSoundSets.CORAL_BLOCK)     return "minecraft:brain_coral_block";
        if (sound == BlockSoundSets.NETHER_BRICKS)   return "minecraft:nether_bricks";
        if (sound == BlockSoundSets.NYLIUM)          return "minecraft:crimson_nylium";
        if (sound == BlockSoundSets.NETHERRACK)      return "minecraft:netherrack";
        if (sound == BlockSoundSets.SOUL_SAND)       return "minecraft:soul_sand";
        if (sound == BlockSoundSets.SOUL_SOIL)       return "minecraft:soul_soil";
        if (sound == BlockSoundSets.BASALT)          return "minecraft:basalt";
        if (sound == BlockSoundSets.MOSS)            return "minecraft:moss_block";
        if (sound == BlockSoundSets.MUD)             return "minecraft:mud";
        if (sound == BlockSoundSets.MUDDY_MANGROVE_ROOTS) return "minecraft:muddy_mangrove_roots";
        if (sound == BlockSoundSets.ROOTED_DIRT)     return "minecraft:rooted_dirt";
        if (sound == BlockSoundSets.PACKED_MUD)      return "minecraft:packed_mud";
        if (sound == BlockSoundSets.DEEPSLATE)       return "minecraft:deepslate";
        if (sound == BlockSoundSets.CALCITE)         return "minecraft:calcite";
        if (sound == BlockSoundSets.TUFF)            return "minecraft:tuff";
        if (sound == BlockSoundSets.DRIPSTONE_BLOCK) return "minecraft:dripstone_block";
        if (sound == BlockSoundSets.AMETHYST_BLOCK)        return "minecraft:amethyst_block";
        return "minecraft:stone";
    }

    public Map<String, RegisteredBlock> getBlocks() { return blocks; }
    public Map<String, RegisteredItem> getItems() { return items; }
}
