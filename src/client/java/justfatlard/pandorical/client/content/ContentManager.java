package justfatlard.pandorical.client.content;

import com.google.common.collect.ImmutableSet;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import justfatlard.pandorical.Pandorical;
import justfatlard.pandorical.api.EntityRendererRegistry;
import justfatlard.pandorical.client.renderer.ClientEntityRendererRegistry;
import justfatlard.pandorical.protocol.*;
import justfatlard.pandorical.rail.RailCollision;
import net.fabricmc.fabric.api.client.networking.v1.ClientConfigurationNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.LoadingOverlay;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackMetadataResources;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackCompatibility;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.repository.RepositorySource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Util;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ToolMaterial;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.item.crafting.RecipeBookCategory;
import net.minecraft.world.item.equipment.EquipmentAssets;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

import java.io.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;

/**
 * Client-side content sync: registers the server's blocks, items and registry stubs, fills the
 * {@link VirtualResourcePack}, reloads resources and acknowledges the server. Two paths:
 *
 * <p><b>Configuration phase</b>, driven by the server's PandoricalSyncTask, on the network thread:
 * {@link #handleConfigSyncContent} and {@link #handleConfigSyncAssets} collect chunks, then
 * {@link #forceFinalizeConfig} unpacks, registers with {@link StateIds#AT_JOIN}, reloads on the
 * render thread if the pack holds anything, and acks once that is done ({@link #ackConfigReady}).
 * At JOIN, PandoricalClient calls {@link #remapBlockStateIds}.
 *
 * <p><b>Play phase</b>, the fallback when the configuration phase did not make the client
 * content-ready, on the client thread: {@link #handleSyncContent} and {@link #handleSyncAssets}
 * collect, then {@link #forceFinalize} registers with {@link StateIds#AT_REGISTRATION} unless the
 * configuration phase already did, injects the pack and acks without waiting for the reload.
 * {@link #tick} finalizes with what arrived after {@link #SYNC_TIMEOUT_MS}.
 *
 * <p>Both register through {@link #registerContent} between unfreezing and re-freezing
 * {@link #SYNCED_REGISTRIES}. {@link #reset} clears both.
 */
public class ContentManager {
    private static final VirtualResourcePack virtualPack = new VirtualResourcePack();
    private static volatile SyncContentS2C pendingContent = null;
    private static final List<byte[]> assetChunks = new ArrayList<>();
    private static volatile int expectedAssetChunks = -1; // -1 = not yet known
    private static volatile boolean contentRegistered = false;
    private static long syncStartTime = 0;

    // Lookups on an unfrozen registry may miss entries registered during this sync.
    private static final Map<Identifier, Block> registeredBlocks = new HashMap<>();

    /** Blocks this connection found already registered, built for whatever server the game first joined. */
    private static final Set<Identifier> reusedBlocks = new HashSet<>();

    /**
     * Blocks a server has changed since this game built them. A registry cannot take a block back,
     * so only a restart rebuilds them; until the player is told, kept to say once they exist.
     */
    private static volatile List<String> staleBlocks = List.of();

    private static final int MAX_ASSET_CHUNKS = 8192;

    private static final int MAX_CONTENT_CHUNKS = 512;
    private static final int MAX_ASSET_BYTES = 50 * 1024 * 1024;
    private static final int MAX_SINGLE_ASSET = 10 * 1024 * 1024;
    private static final long SYNC_TIMEOUT_MS = 30_000;

    public static void reset() {
        pendingContent = null;
        RailCollision.setSolid(false);
        assetChunks.clear();
        expectedAssetChunks = -1;
        contentRegistered = false;
        syncStartTime = 0;
        syncing = false;
        configPhaseSynced = false;
        configReloadDone = false;
        registeredBlocks.clear();
        reusedBlocks.clear();
        StandInSounds.forget();
        StandInSky.forget();
        climbable.clear();
        interactive.clear();
        pendingConfigContent = null;
        registeredContent = null;
        placements = null;
        configAssetChunks.clear();
        expectedConfigAssetChunks = -1;
        configContentChunks.clear();
        expectedConfigContentChunks = -1;
        playContentChunks.clear();
        configAssetsToCache = null;
        configAssetsUnpacked = null;
        reloadWaiter = null;
        packContents = null;

        // The last server's assets stay in the atlases and Language table until the next join
        // reloads. Do not reload here: a reload on disconnect hangs the loading screen.
        virtualPack.clear();
    }

    private static volatile boolean syncing = false;
    private static volatile boolean configPhaseSynced = false;

    private static volatile SyncContentConfigS2C pendingConfigContent = null;
    private static volatile SyncedContent registeredContent = null;

    /** Nothing may be registered until every chunk lands, or Fabric's registry sync fails. */
    private static final List<SyncContentConfigS2C> configContentChunks = new ArrayList<>();
    private static volatile int expectedConfigContentChunks = -1;
    private static final List<byte[]> configAssetChunks = new ArrayList<>();
    private static volatile int expectedConfigAssetChunks = -1;
    /** The hash the server offered and this client is downloading, to cache once it has it all. */
    private static volatile String configAssetsToCache = null;
    /** A cache hit's assets, already unpacked when the cache checked them. */
    private static volatile byte[] configAssetsUnpacked = null;

    public static boolean isSyncing() { return syncing && !contentRegistered; }


    public static String getSyncStatus() {
        if (!syncing) return "";
        if (pendingContent == null) return "Connecting to server...";
        if (expectedAssetChunks <= 0) return "Registering content...";
        int received = 0;
        for (byte[] chunk : assetChunks) {
            if (chunk != null) received++;
        }
        if (received < expectedAssetChunks) {
            return String.format("Syncing assets... %d/%d", received, expectedAssetChunks);
        }
        return "Registering content...";
    }

    public static void handleSyncContent(SyncContentS2C payload) {
        pendingContent = payload;
        expectedAssetChunks = payload.expectedAssetChunks();
        syncStartTime = System.currentTimeMillis();
        syncing = true;
        Pandorical.LOGGER.info("Received content sync: {} blocks, {} items, expecting {} asset chunks",
            payload.blocks().size(), payload.items().size(), expectedAssetChunks);

        tryFinalize();
    }

    /** The play-phase fallback in chunks: nothing is registered until every one has landed. */
    private static final List<SyncContentConfigS2C> playContentChunks = new ArrayList<>();

    public static void handleSyncContentChunk(SyncContentConfigS2C chunk) {
        if (pendingContent != null || contentRegistered) {
            Pandorical.LOGGER.warn("Received a content chunk after the content sync was complete; ignoring it");
            return;
        }
        int total = chunk.totalChunks();
        if (total <= 0 || total > MAX_CONTENT_CHUNKS || chunk.chunkIndex() < 0 || chunk.chunkIndex() >= total
                || (!playContentChunks.isEmpty() && playContentChunks.size() != total)) {
            Pandorical.LOGGER.warn("Rejecting content chunk {}/{} (max {})", chunk.chunkIndex(), total, MAX_CONTENT_CHUNKS);
            return;
        }
        if (playContentChunks.isEmpty()) {
            for (int i = 0; i < total; i++) playContentChunks.add(null);
            syncStartTime = System.currentTimeMillis();
            syncing = true;
        }
        playContentChunks.set(chunk.chunkIndex(), chunk);
        Pandorical.LOGGER.debug("Received content chunk {}/{}", chunk.chunkIndex() + 1, total);

        if (playContentChunks.stream().noneMatch(Objects::isNull)) {
            SyncContentS2C whole = ContentChunks.join(playContentChunks);
            playContentChunks.clear();
            handleSyncContent(whole);
        }
    }

    public static void handleSyncAssets(SyncAssetsS2C payload) {
        if (contentRegistered) {
            Pandorical.LOGGER.warn("Received asset chunk after content already registered — ignoring");
            return;
        }

        expectedAssetChunks = payload.totalChunks();
        if (syncStartTime == 0) syncStartTime = System.currentTimeMillis();

        // totalChunks is the sender's claim too, so both are bounded by a constant before the
        // fill loop allocates.
        if (payload.totalChunks() < 0 || payload.totalChunks() > MAX_ASSET_CHUNKS
                || payload.chunkIndex() < 0 || payload.chunkIndex() >= payload.totalChunks()) {
            Pandorical.LOGGER.warn("Rejecting asset chunk {}/{} (max {})",
                payload.chunkIndex(), payload.totalChunks(), MAX_ASSET_CHUNKS);
            return;
        }

        while (assetChunks.size() <= payload.chunkIndex()) {
            assetChunks.add(null);
        }
        assetChunks.set(payload.chunkIndex(), payload.data());

        Pandorical.LOGGER.debug("Received asset chunk {}/{}", payload.chunkIndex() + 1, payload.totalChunks());

        tryFinalize();
    }

    public static void tick() {
        watchReload();
        if (syncStartTime > 0 && !contentRegistered) {
            if (System.currentTimeMillis() - syncStartTime > SYNC_TIMEOUT_MS) {
                Pandorical.LOGGER.warn("Content sync timed out after {}ms — finalizing with available data",
                    SYNC_TIMEOUT_MS);
                if (expectedAssetChunks > 0) {
                    long received = assetChunks.stream().filter(Objects::nonNull).count();
                    Pandorical.LOGGER.warn("Received {}/{} asset chunks before timeout", received, expectedAssetChunks);
                }
                forceFinalize();
            }
        }
    }

    /**
     * The client predicts the whole dig from these and the server does not correct it until the
     * block breaks. A negative value keeps the base block's.
     */
    private static void applyMiningProperties(BlockBehaviour.Properties props,
            SyncContentS2C.BlockEntry entry) {
        if (entry.destroyTime() >= 0.0F) {
            props.destroyTime(entry.destroyTime());
        }
        // The field, because the builder method can only turn this on.
        if (entry.requiresCorrectTool() >= 0) {
            props.requiresCorrectToolForDrops = entry.requiresCorrectTool() == 1;
        }
    }

    public static void handleConfigSyncContent(SyncContentConfigS2C payload) {
        if (configPhaseSynced) {
            Pandorical.LOGGER.warn("Config phase: received content chunk after already synced — ignoring");
            return;
        }

        int total = payload.totalChunks();
        if (total <= 0 || total > MAX_CONTENT_CHUNKS
                || payload.chunkIndex() < 0 || payload.chunkIndex() >= total) {
            Pandorical.LOGGER.warn("Rejecting config content chunk {}/{} (max {})",
                payload.chunkIndex(), total, MAX_CONTENT_CHUNKS);
            return;
        }

        // Not syncStartTime: that times out the play-phase fallback, whose finalize sends on a
        // play connection the configuration phase does not have yet.
        expectedConfigContentChunks = total;
        expectedConfigAssetChunks = payload.expectedAssetChunks();
        syncing = true;

        while (configContentChunks.size() <= payload.chunkIndex()) {
            configContentChunks.add(null);
        }
        configContentChunks.set(payload.chunkIndex(), payload);

        Pandorical.LOGGER.info("Config phase: content chunk {}/{} ({} blocks, {} items), expecting {} asset chunks",
            payload.chunkIndex() + 1, total, payload.blocks().size(), payload.items().size(),
            expectedConfigAssetChunks);

        if (allConfigContentReceived()) {
            pendingConfigContent = joinConfigContent();
        }

        tryFinalizeConfig();
    }

    private static boolean allConfigContentReceived() {
        if (expectedConfigContentChunks <= 0) return false;
        return configContentChunks.size() == expectedConfigContentChunks
            && configContentChunks.stream().noneMatch(Objects::isNull);
    }

    /** Only blocks and items are split across chunks; every chunk carries the same stub lists. */
    private static SyncContentConfigS2C joinConfigContent() {
        var blocks = new ArrayList<SyncContentS2C.BlockEntry>();
        var items = new ArrayList<SyncContentS2C.ItemEntry>();
        for (SyncContentConfigS2C chunk : configContentChunks) {
            blocks.addAll(chunk.blocks());
            items.addAll(chunk.items());
        }

        SyncContentConfigS2C first = configContentChunks.get(0);
        Pandorical.LOGGER.info("Config phase: {} content chunk(s) assembled — {} blocks, {} items",
            configContentChunks.size(), blocks.size(), items.size());

        return new SyncContentConfigS2C(blocks, items, 0, 1, first.expectedAssetChunks(),
            first.entityTypes(), first.blockEntityTypes(), first.villagerProfessions(),
            first.poiTypes(), first.menuTypes(), first.recipeBookCategories(), first.solidRails());
    }

    public static void handleConfigSyncAssets(SyncAssetsConfigS2C payload) {
        if (configPhaseSynced) {
            Pandorical.LOGGER.warn("Config phase: received asset chunk after already synced — ignoring");
            return;
        }

        expectedConfigAssetChunks = payload.totalChunks();

        if (payload.totalChunks() < 0 || payload.totalChunks() > MAX_ASSET_CHUNKS
                || payload.chunkIndex() < 0 || payload.chunkIndex() >= payload.totalChunks()) {
            Pandorical.LOGGER.warn("Rejecting config asset chunk {}/{} (max {})",
                payload.chunkIndex(), payload.totalChunks(), MAX_ASSET_CHUNKS);
            return;
        }

        while (configAssetChunks.size() <= payload.chunkIndex()) {
            configAssetChunks.add(null);
        }
        configAssetChunks.set(payload.chunkIndex(), payload.data());

        Pandorical.LOGGER.debug("Config phase: received asset chunk {}/{}", payload.chunkIndex() + 1, payload.totalChunks());

        tryFinalizeConfig();
    }

    /**
     * Tells the server whether it must send the assets. Cached ones stand in for every chunk at
     * once, so finalizing cannot tell them from a download.
     */
    public static void handleConfigAssetsOffer(AssetsOfferConfigS2C offer) {
        if (configPhaseSynced) return;
        String sha = offer.sha256();
        AssetCache.Loaded cached = AssetCache.load(sha, MAX_ASSET_BYTES);
        if (cached == null) {
            configAssetsToCache = sha;
            Pandorical.LOGGER.info("Config phase: assets {} not cached; downloading {} chunk(s)",
                sha.substring(0, Math.min(12, sha.length())), offer.totalChunks());
            ClientConfigurationNetworking.send(new AssetsWantConfigC2S(true));
            return;
        }
        Pandorical.LOGGER.info("Config phase: assets {} cached ({} bytes); skipping the download",
            sha.substring(0, 12), cached.gz().length);
        synchronized (ContentManager.class) {
            configAssetChunks.clear();
            configAssetChunks.add(cached.gz());
            configAssetsUnpacked = cached.unpacked();
            expectedConfigAssetChunks = 1;
        }
        ClientConfigurationNetworking.send(new AssetsWantConfigC2S(false));
        tryFinalizeConfig();
    }

    private static boolean allConfigAssetsReceived() {
        if (expectedConfigAssetChunks == 0) return true;
        if (expectedConfigAssetChunks < 0) return false;
        return configAssetChunks.size() == expectedConfigAssetChunks
            && configAssetChunks.stream().noneMatch(Objects::isNull);
    }

    private static void tryFinalizeConfig() {
        if (pendingConfigContent == null) return;
        if (!allConfigContentReceived()) return;
        if (configPhaseSynced) return;
        if (!allConfigAssetsReceived()) return;
        forceFinalizeConfig();
    }

    private static synchronized void forceFinalizeConfig() {
        if (configPhaseSynced) return;
        configPhaseSynced = true;
        contentRegistered = true;
        syncStartTime = 0;

        SyncContentConfigS2C content = pendingConfigContent;
        if (content == null) {
            ClientConfigurationNetworking.send(new ContentReadyConfigC2S());
            return;
        }

        String assetsSha256 = null;
        if (expectedConfigAssetChunks > 0) {
            byte[] gz = joined(configAssetChunks);
            assetsSha256 = AssetCache.sha256(gz);
            byte[] unpacked = configAssetsUnpacked;
            configAssetsUnpacked = null;
            if (unpacked != null) readAssets(unpacked, true);
            else unpackAssets(configAssetChunks, true);
            String toCache = configAssetsToCache;
            configAssetsToCache = null;
            if (toCache != null) {
                Util.ioPool().execute(() -> AssetCache.store(toCache, gz, MAX_ASSET_BYTES));
            }
        }

        // No reconnect fast path: each register method is idempotent per entry, and a mod
        // installed on both sides pre-registers its own entries, so "some present" does not
        // mean "all present".
        {
            for (Registry<?> registry : SYNCED_REGISTRIES) unfreezeRegistry(registry);

            try {
                int stubCount = registerContent(content, StateIds.AT_JOIN);

                Pandorical.LOGGER.info("Config phase: registered {} blocks, {} items, and {} additional registry stubs",
                    content.blocks().size(), content.items().size(), stubCount);
            } finally {
                try {
                    for (Registry<?> registry : SYNCED_REGISTRIES) freezeRegistry(registry);
                } catch (Exception e) {
                    Pandorical.LOGGER.warn("Failed to re-freeze registries: {}", e.getMessage());
                }
            }
        }

        Set<String> blockIds = new HashSet<>();
        for (SyncContentS2C.BlockEntry entry : content.blocks()) blockIds.add(entry.id());
        PackContents contents = assetsSha256 == null ? null : new PackContents(assetsSha256, Set.copyOf(blockIds));
        packContents = contents;

        // Reload before a level exists, as vanilla does for a server resource pack: a reload
        // during level creation crashes some Windows OpenGL drivers (MC-311345). The ack waits
        // for it, so the server holds the login until then.
        if (virtualPack.hasResources()) {
            Minecraft.getInstance().execute(() -> {
                PackContents baked = bakedContents;
                if (contents != null && packSourceInjected && baked != null && baked.covers(contents)) {
                    reuseBakedPack();
                    ackConfigReady();
                } else {
                    injectResourcePack(ContentManager::ackConfigReady);
                }
            });
        } else {
            ackConfigReady();
        }
    }

    private static volatile boolean configReloadDone = false;

    /** What the virtual pack holds: the asset bytes and the blocks registered against them. */
    private record PackContents(String assetsSha256, Set<String> blocks) {
        boolean covers(PackContents wanted) {
            return assetsSha256.equals(wanted.assetsSha256) && blocks.containsAll(wanted.blocks);
        }
    }

    /** Null while the virtual pack holds anything other than one config-phase sync's assets. */
    private static volatile PackContents packContents = null;
    /** What the last reload to read the virtual pack found in it: the models and atlases it built. */
    private static volatile PackContents bakedContents = null;

    public static boolean wasConfigReloadDone() {
        return configReloadDone;
    }

    /**
     * The same assets and blocks as the last reload already built models and atlases for, as on
     * a rejoin: everything a reload would add is already there, so the join skips it.
     */
    private static void reuseBakedPack() {
        Minecraft client = Minecraft.getInstance();
        registerBlockColors(client);
        registerCreativeTabItems();
        Pandorical.LOGGER.info("Config phase: these assets were loaded by the last reload; joining without another");
    }

    private static void ackConfigReady() {
        configReloadDone = true;
        try {
            ClientConfigurationNetworking.send(new ContentReadyConfigC2S());
            Pandorical.LOGGER.info("Config phase: sent ContentReadyConfigC2S acknowledgment");
        } catch (Exception e) {
            Pandorical.LOGGER.warn("Config phase: could not acknowledge content sync: {}", e.toString());
        }
    }

    private static final Set<Block> climbable =
        Collections.newSetFromMap(new ConcurrentHashMap<>());

    /** A set, not a constructor flag: a reconnect reuses the previous session's block objects. */
    private static final Set<Block> interactive =
        Collections.newSetFromMap(new IdentityHashMap<>());

    public static boolean isInteractive(BlockState state) {
        return !interactive.isEmpty() && interactive.contains(state.getBlock());
    }

    public static boolean isClimbable(BlockState state) {
        return !climbable.isEmpty() && climbable.contains(state.getBlock());
    }

    private static void unpackAssets(List<byte[]> chunks, boolean configPhase) {
        try {
            long totalSize = chunks.stream().filter(Objects::nonNull).mapToLong(c -> c.length).sum();
            if (totalSize > MAX_ASSET_BYTES) {
                Pandorical.LOGGER.error(configPhase
                    ? "Config phase: asset data too large: {} bytes (max {})"
                    : "Asset data too large: {} bytes (max {})", totalSize, MAX_ASSET_BYTES);
                return;
            }

            ByteArrayOutputStream assembled = new ByteArrayOutputStream();
            for (byte[] chunk : chunks) {
                if (chunk != null) assembled.write(chunk);
            }

            byte[] compressed = assembled.toByteArray();
            ByteArrayOutputStream decompressedBaos = new ByteArrayOutputStream();
            try (GZIPInputStream gzis = new GZIPInputStream(new ByteArrayInputStream(compressed))) {
                byte[] buf = new byte[8192];
                int read;
                long total = 0;
                while ((read = gzis.read(buf)) != -1) {
                    total += read;
                    if (total > MAX_ASSET_BYTES) {
                        Pandorical.LOGGER.error(configPhase
                            ? "Config phase: decompressed data exceeds {}MB limit"
                            : "Decompressed asset data exceeds {}MB limit — aborting",
                            MAX_ASSET_BYTES / 1024 / 1024);
                        return;
                    }
                    decompressedBaos.write(buf, 0, read);
                }
            }

            readAssets(decompressedBaos.toByteArray(), configPhase);
        } catch (IOException e) {
            Pandorical.LOGGER.error(configPhase
                ? "Config phase: failed to unpack assets: {}"
                : "Failed to unpack assets: {}", e.getMessage(), e);
        }
    }

    /** The unpacked assets, path by path, into the virtual pack. */
    private static void readAssets(byte[] unpacked, boolean configPhase) {
        try {
            DataInputStream dis = new DataInputStream(new ByteArrayInputStream(unpacked));
            int count = 0;
            while (dis.available() > 0) {
                String path = dis.readUTF();
                int len = dis.readInt();
                if (len < 0 || len > MAX_SINGLE_ASSET) {
                    Pandorical.LOGGER.error(configPhase
                        ? "Config phase: asset '{}' has invalid size: {} bytes"
                        : "Asset '{}' has invalid size: {} bytes", path, len);
                    break;
                }
                byte[] data = new byte[len];
                dis.readFully(data);
                virtualPack.addResource(path, data);
                count++;
            }

            Pandorical.LOGGER.info(configPhase
                ? "Config phase: unpacked {} assets"
                : "Unpacked {} assets from server", count);
        } catch (IOException e) {
            Pandorical.LOGGER.error(configPhase
                ? "Config phase: failed to unpack assets: {}"
                : "Failed to unpack assets: {}", e.getMessage(), e);
        }
    }

    private static byte[] joined(List<byte[]> chunks) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] chunk : chunks) {
            if (chunk != null) out.writeBytes(chunk);
        }
        return out.toByteArray();
    }

    public static boolean wasConfigPhaseSynced() {
        return configPhaseSynced;
    }

    private static boolean allAssetsReceived() {
        if (expectedAssetChunks == 0) return true;
        if (expectedAssetChunks < 0) return false;
        return assetChunks.size() == expectedAssetChunks
            && assetChunks.stream().noneMatch(Objects::isNull);
    }

    private static void tryFinalize() {
        if (pendingContent == null) return;
        if (contentRegistered) return;
        if (!allAssetsReceived()) return;
        forceFinalize();
    }

    private static synchronized void forceFinalize() {
        if (contentRegistered) return;
        contentRegistered = true;
        syncStartTime = 0;

        SyncContentS2C content = pendingContent;
        if (content == null) {
            ClientPlayNetworking.send(new ContentReadyC2S());
            return;
        }

        if (!configPhaseSynced) {
            for (Registry<?> registry : SYNCED_REGISTRIES) unfreezeRegistry(registry);

            try {
                int stubCount = registerContent(content, StateIds.AT_REGISTRATION);

                sweepUnmappedStateIds(content.blocks());

                Pandorical.LOGGER.info("Play phase fallback: registered {} blocks, {} items, and {} stubs on client",
                    content.blocks().size(), content.items().size(), stubCount);
            } finally {
                for (Registry<?> registry : SYNCED_REGISTRIES) freezeRegistry(registry);
            }
        } else {
            Pandorical.LOGGER.debug("Play phase: skipping block/item/stub registration — already done in config phase");
        }

        if (assetChunks.stream().anyMatch(Objects::nonNull)) {
            packContents = null;
            unpackAssets(assetChunks, false);
        }
        injectResourcePack();

        ClientPlayNetworking.send(new ContentReadyC2S());
    }

    /** The caller unfreezes {@link #SYNCED_REGISTRIES}. Returns how many stubs were registered. */
    private static int registerContent(SyncedContent content, StateIds stateIds) {
        registeredContent = content;
        RailCollision.setSolid(content.solidRails());
        for (SyncContentS2C.BlockEntry entry : content.blocks()) {
            registerBlock(entry, stateIds);
        }
        for (SyncContentS2C.ItemEntry entry : content.items()) {
            registerItem(entry);
        }

        int stubCount = 0;
        stubCount += registerEntityTypeStubs(content.entityTypes());
        stubCount += registerBlockEntityTypeStubs(content.blockEntityTypes());
        stubCount += registerVillagerProfessionStubs(content.villagerProfessions());
        stubCount += registerPoiTypeStubs(content.poiTypes());
        stubCount += registerMenuTypeStubs(content.menuTypes());
        stubCount += registerRecipeBookCategoryStubs(content.recipeBookCategories());
        return stubCount;
    }

    private static boolean packSourceInjected = false;

    public static void injectResourcePack() {
        injectResourcePack(() -> {});
    }

    /**
     * {@code afterReload} runs exactly once on every path, a throw included: after the reload,
     * or at once when there is nothing to reload. A caller waiting to ack depends on it.
     */
    public static void injectResourcePack(Runnable afterReload) {
        AtomicBoolean ran = new AtomicBoolean();
        Runnable once = () -> {
            if (ran.compareAndSet(false, true)) afterReload.run();
        };
        try {
            injectAndReload(once);
        } catch (RuntimeException e) {
            Pandorical.LOGGER.error("Could not put the synced pack in place", e);
            once.run();
        }
    }

    private static void injectAndReload(Runnable afterReload) {
        if (!virtualPack.hasResources()) {
            Pandorical.LOGGER.warn("Virtual pack has no resources — skipping injection");
            afterReload.run();
            return;
        }

        Minecraft client = Minecraft.getInstance();
        if (client == null) {
            Pandorical.LOGGER.warn("Minecraft client is null — cannot inject resource pack");
            afterReload.run();
            return;
        }

        var namespaces = virtualPack.getNamespaces(PackType.CLIENT_RESOURCES);
        Pandorical.LOGGER.info("Virtual pack contains {} namespaces: {}", namespaces.size(), namespaces);

        // A RepositorySource keeps the pack in every later reload. Once per game: the source
        // reads the static pack.
        try {
            var packRepo = client.getResourcePackRepository();
            if (packSourceInjected) {
                Pandorical.LOGGER.debug("Pandorical virtual pack source already registered");
            } else {
            var sourcesField = PackRepository.class.getDeclaredField("sources");
            sourcesField.setAccessible(true);
            @SuppressWarnings("unchecked")
            var sources = (Set<RepositorySource>) sourcesField.get(packRepo);

            var pandoricalSource = new RepositorySource() {
                @Override
                public void loadPacks(Consumer<Pack> consumer) {
                    Pandorical.LOGGER.debug("PackRepository is loading packs — providing Pandorical virtual pack");
                    var supplier = new Pack.ResourcesSupplier() {
                        @Override
                        public PackMetadataResources openMetadata(PackLocationInfo info) { return virtualPack; }
                        @Override
                        public Stream<PackResources> openResources(PackLocationInfo info, Pack.Metadata metadata) {
                            bakedContents = packContents;
                            return Stream.of(virtualPack);
                        }
                    };

                    var metadata = new Pack.Metadata(
                        Component.literal("How the mods Pandorical draws look and sound"),
                        PackCompatibility.COMPATIBLE,
                        FeatureFlags.DEFAULT_FLAGS,
                        List.of()
                    );

                    var pack = new Pack(
                        virtualPack.location(),
                        supplier,
                        metadata,
                        new PackSelectionConfig(true, Pack.Position.TOP, false)
                    );
                    consumer.accept(pack);
                }
            };

            var mutableSources = new LinkedHashSet<>(sources);
            mutableSources.add(pandoricalSource);
            sourcesField.set(packRepo, mutableSources);
            packSourceInjected = true;

            Pandorical.LOGGER.info("Added Pandorical virtual pack source to PackRepository ({} sources total) — triggering reload",
                mutableSources.size());
            }
        } catch (Exception e) {
            Pandorical.LOGGER.error("Failed to add virtual pack source: {}", e.getMessage(), e);
            afterReload.run();
            return;
        }

        // Both before the reload: tints so tinted models render right, and tab items because
        // tab contents are rebuilt during it.
        registerBlockColors(client);
        registerCreativeTabItems();

        reloadWaiter = afterReload;
        reloadStartedAt = System.currentTimeMillis();
        ticksWithoutOverlay = 0;
        CompletableFuture<Void> reload = client.reloadResourcePacks();
        reload.whenComplete((unused, error) -> {
            if (error != null) {
                Pandorical.LOGGER.error("Resource reload failed: {}", error.toString());
                bakedContents = null;
            }
            reloadWaiter = null;
            afterReload.run();
        });
        reload.thenRun(() -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.levelRenderer != null && mc.level != null) {
                mc.levelRenderer.invalidateCompiledGeometry(
                    mc.level,
                    mc.options,
                    mc.gameRenderer.mainCamera(),
                    mc.getBlockColors()
                );
                Pandorical.LOGGER.info("Resource reload complete — invalidated compiled geometry for full re-render");
            }

            var repo = mc.getResourcePackRepository();
            boolean found = false;
            for (var pack : repo.getSelectedPacks()) {
                if ("pandorical_virtual".equals(pack.getId())) {
                    found = true;
                    break;
                }
            }
            if (found) {
                Pandorical.LOGGER.info("Pandorical virtual pack is in selected packs — models should load");
            } else {
                Pandorical.LOGGER.error("Pandorical virtual pack NOT found in selected packs! Available: {}, Selected: {}",
                    repo.getAvailableIds(), repo.getSelectedIds());
            }

        });
    }

    /**
     * The reload's caller, until the reload answers. Minecraft never completes the future of a
     * reload that failed: it drops the player's resource packs, reloads without them and leaves
     * the first one hanging. Nor does it finish one while the window is hidden. A login waiting on
     * it waits out the server's five minutes, so {@link #watchReload} answers for it.
     */
    private static volatile Runnable reloadWaiter = null;
    private static volatile long reloadStartedAt = 0;
    private static int ticksWithoutOverlay = 0;
    /** Two seconds with no loading screen up: Minecraft starts a queued reload within a tick. */
    private static final int ABANDONED_TICKS = 40;
    /** Under the server's five minutes, so the login goes on rather than being dropped. */
    private static final long RELOAD_DEADLINE_MS = 4 * 60_000;

    private static void watchReload() {
        Runnable waiting = reloadWaiter;
        if (waiting == null) return;

        boolean loading = Minecraft.getInstance().gui.overlay() instanceof LoadingOverlay;
        ticksWithoutOverlay = loading ? 0 : ticksWithoutOverlay + 1;
        long waited = System.currentTimeMillis() - reloadStartedAt;
        if (ticksWithoutOverlay < ABANDONED_TICKS && waited < RELOAD_DEADLINE_MS) return;

        reloadWaiter = null;
        bakedContents = null;
        Pandorical.LOGGER.error(ticksWithoutOverlay >= ABANDONED_TICKS
            ? "Resource reload was abandoned (Minecraft rolls back a failed reload without answering); going on without it"
            : "Resource reload still unfinished after {}s; going on without it", waited / 1000);
        waiting.run();
    }

    /** Where the server's tabs put each synced item; null until a server that sends it says, and then the tabs follow it. */
    private static volatile List<justfatlard.pandorical.protocol.CreativePlacementsConfigS2C.Entry> placements = null;

    public static void receivePlacements(justfatlard.pandorical.protocol.CreativePlacementsConfigS2C payload) {
        placements = List.copyOf(payload.placements());
    }

    /** One synced item for a tab: after {@code after}, first in the tab where {@code first}, or else at its end. */
    private record TabPlacement(Item item, Item after, boolean first) {}

    private static void registerCreativeTabItems() {
        SyncedContent content = registeredContent;
        if (content == null) return;
        try {
            Map<ResourceKey<CreativeModeTab>, List<TabPlacement>> byTab = new LinkedHashMap<>();
            var told = placements;
            if (told != null) placeAsTold(told, byTab);
            else guessTabs(content, byTab);
            // Every tab heard from before is emptied, so one this server leaves out keeps nothing from the last
            for (var tab : tabItems.keySet()) byTab.putIfAbsent(tab, List.of());
            int total = 0;
            for (var entry : byTab.entrySet()) {
                registerForTab(entry.getKey(), entry.getValue());
                total += entry.getValue().size();
            }
            Pandorical.LOGGER.info("Registered {} items for creative tabs, {}", total,
                told != null ? "where the server's tabs put them" : "in tabs guessed from their names");
        } catch (Exception e) {
            Pandorical.LOGGER.warn("Failed to register creative tab items: {}", e.getMessage());
        }
    }

    private static void placeAsTold(List<justfatlard.pandorical.protocol.CreativePlacementsConfigS2C.Entry> told,
                                    Map<ResourceKey<CreativeModeTab>, List<TabPlacement>> byTab) {
        for (var entry : told) {
            Identifier tabId = Identifier.tryParse(entry.tab());
            Identifier itemId = Identifier.tryParse(entry.item());
            if (tabId == null || itemId == null) continue;
            Item item = BuiltInRegistries.ITEM.getValue(itemId);
            if (item == null || item == Items.AIR) continue;
            Identifier afterId = entry.after().isEmpty() ? null : Identifier.tryParse(entry.after());
            Item after = afterId == null ? null : BuiltInRegistries.ITEM.getValue(afterId);
            if (after == Items.AIR) after = null;
            byTab.computeIfAbsent(ResourceKey.create(Registries.CREATIVE_MODE_TAB, tabId), k -> new ArrayList<>())
                .add(new TabPlacement(item, after, entry.after().isEmpty()));
        }
    }

    /** From a server that does not say where its items go: a tab guessed from each item's kind and name, at its end. */
    private static void guessTabs(SyncedContent content, Map<ResourceKey<CreativeModeTab>, List<TabPlacement>> byTab) {
        for (SyncContentS2C.ItemEntry entry : content.items()) {
            Identifier id = Identifier.tryParse(entry.id());
            if (id == null) continue;
            Item item = BuiltInRegistries.ITEM.getValue(id);
            if (item == null || item == Items.AIR) continue;

            ResourceKey<CreativeModeTab> tab;
            if (!entry.equipSlot().isEmpty()) {
                tab = CreativeModeTabs.COMBAT;
            } else if (!entry.toolType().isEmpty()) {
                tab = CreativeModeTabs.TOOLS_AND_UTILITIES;
            } else if (item instanceof BlockItem) {
                String blockId = entry.id();
                if (blockId.contains("slab") || blockId.contains("stair") || blockId.contains("fence")
                        || blockId.contains("wall") || blockId.contains("post") || blockId.contains("floor")) {
                    tab = CreativeModeTabs.BUILDING_BLOCKS;
                } else if (blockId.contains("crop") || blockId.contains("flower") || blockId.contains("bush")
                        || blockId.contains("sapling") || blockId.contains("grass") || blockId.contains("moss")
                        || blockId.contains("vine") || blockId.contains("mushroom") || blockId.contains("fern")
                        || blockId.contains("leaf") || blockId.contains("petals") || blockId.contains("snow")) {
                    tab = CreativeModeTabs.NATURAL_BLOCKS;
                } else {
                    tab = CreativeModeTabs.FUNCTIONAL_BLOCKS;
                }
            } else {
                tab = CreativeModeTabs.INGREDIENTS;
            }
            byTab.computeIfAbsent(tab, k -> new ArrayList<>()).add(new TabPlacement(item, null, false));
        }
    }

    private static final Map<ResourceKey<CreativeModeTab>, List<TabPlacement>> tabItems =
        new ConcurrentHashMap<>();

    /**
     * The tab's synced items, in order, each after the item it follows on the server. One the tab
     * already shows is left where it is: on a client that has the mod too, the mod placed it.
     */
    private static void registerForTab(ResourceKey<CreativeModeTab> tabKey, List<TabPlacement> items) {
        boolean listening = tabItems.containsKey(tabKey);
        tabItems.put(tabKey, List.copyOf(items));
        if (listening) return;
        CreativeModeTabEvents
            .modifyOutputEvent(tabKey)
            .register(output -> {
                for (TabPlacement placement : tabItems.getOrDefault(tabKey, List.of())) {
                    if (shows(output.getDisplayStacks(), placement.item())) continue;
                    if (placement.after() != null && shows(output.getDisplayStacks(), placement.after())) {
                        output.insertAfter(placement.after(), placement.item());
                    } else if (placement.first() && !output.getDisplayStacks().isEmpty()) {
                        output.insertBefore(output.getDisplayStacks().getFirst().getItem(), placement.item());
                    } else {
                        output.accept(placement.item());
                    }
                }
            });
    }

    private static boolean shows(List<ItemStack> stacks, Item item) {
        for (ItemStack stack : stacks) if (stack.is(item)) return true;
        return false;
    }


    private static void registerBlockColors(Minecraft client) {
        SyncedContent content = registeredContent;
        if (content == null) return;

        var blockColors = client.getBlockColors();
        int registered = 0;

        for (SyncContentS2C.BlockEntry entry : content.blocks()) {
            try {
                Identifier id = Identifier.tryParse(entry.id());
                if (id == null) continue;

                Block block = BuiltInRegistries.BLOCK.getValue(id);
                if (block == null) continue;

                List<BlockTintSource> tintSources = null;

                String baseBlockId = entry.baseBlockId();
                if (baseBlockId != null && !baseBlockId.isEmpty()) {
                    Identifier baseId = Identifier.tryParse(baseBlockId);
                    if (baseId != null) {
                        Block baseBlock = BuiltInRegistries.BLOCK.getValue(baseId);
                        if (baseBlock != null) {
                            var inherited = blockColors.getTintSources(baseBlock.defaultBlockState());
                            if (inherited != null && !inherited.isEmpty()) {
                                tintSources = inherited;
                            }
                        }
                    }
                }

                // No default tint: break particles take the block colour even where the model has
                // no tintindex. A block wanting one names a tinted base or uses BlockTintApi.
                if (tintSources == null) continue;

                blockColors.register(tintSources, block);
                registered++;
            } catch (Exception e) {
                Pandorical.LOGGER.warn("Failed to register color provider for {}: {}", entry.id(), e.getMessage());
            }
        }

        Pandorical.LOGGER.info("Registered block color providers for {} blocks", registered);
    }

    /** Also picks which path's wording {@link #registerBlock} logs with. */
    private enum StateIds {
        /** Unassigned until {@link #remapBlockStateIds()} runs at JOIN, before chunks decode. */
        AT_JOIN,
        AT_REGISTRATION
    }

    private static void registerBlock(SyncContentS2C.BlockEntry entry, StateIds stateIds) {
        boolean configPhase = stateIds == StateIds.AT_JOIN;
        try {
            Identifier id = Identifier.tryParse(entry.id());
            if (id == null) {
                Pandorical.LOGGER.warn(configPhase
                    ? "Config phase: invalid block ID: '{}'"
                    : "Invalid block ID: '{}'", entry.id());
                return;
            }

            if (BuiltInRegistries.BLOCK.containsKey(id)) {
                Block existing = BuiltInRegistries.BLOCK.getValue(id);
                registeredBlocks.put(id, existing);
                reusedBlocks.add(id);
                DynamicBlock.applyShapeData(existing, entry.shapes());
                // A stand-in from an earlier connection wears what this server says it sounds of
                StandInSounds.wear(entry.id(), existing);
                StandInSky.apply(entry.id(), existing);
                if (entry.climbable()) climbable.add(existing);
                if (entry.interactive()) interactive.add(existing);
                if (configPhase) {
                    Pandorical.LOGGER.debug("Config phase: block {} already registered — reusing", entry.id());
                }
                return;
            }

            Identifier baseId = Identifier.tryParse(entry.baseBlockId());
            BlockBehaviour.Properties props;
            if (baseId != null) {
                Block baseBlock = BuiltInRegistries.BLOCK.getValue(baseId);
                if (baseBlock != null) {
                    props = BlockBehaviour.Properties.ofFullCopy(baseBlock);
                } else {
                    Pandorical.LOGGER.warn(configPhase
                        ? "Config phase: base block '{}' not found for '{}' — using defaults"
                        : "Base block '{}' not found for '{}' — using defaults",
                        entry.baseBlockId(), entry.id());
                    props = BlockBehaviour.Properties.of();
                }
            } else {
                props = BlockBehaviour.Properties.of();
            }

            if (!DynamicBlock.declaresCollision(entry.shapes())) props.noCollision();

            applyMiningProperties(props, entry);

            ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, id);
            props.setId(key);

            Block baseBlock = baseId != null ? BuiltInRegistries.BLOCK.getValue(baseId) : null;
            List<Property<?>> stateProps = new ArrayList<>();
            for (String propSpec : entry.stateProperties()) {
                StatePropertySpec spec = StatePropertySpec.parse(propSpec, entry.id());
                var prop = DynamicBlock.resolveProperty(spec.name(), baseBlock, spec.valueCount(), spec.intMin(),
                    spec.type(), spec.enumValues());
                if (prop != null) {
                    stateProps.add(prop);
                } else {
                    Pandorical.LOGGER.warn(configPhase
                        ? "Config phase: unknown state property '{}' (type={}, values={}) for block '{}'"
                        : "Unknown state property '{}' (type={}, values={}) for block '{}'",
                        spec.name(), spec.type(), spec.valueCount(), entry.id());
                }
            }

            // Light is fixed into each state as the block is built.
            byte[] light = entry.lightData();
            if (light != null && light.length > 0) {
                props.lightLevel(state -> DynamicBlock.lightFor(state, light));
            }
            Block block = createBlock(props, stateProps, baseBlock, entry.stateProperties());
            Registry.register(BuiltInRegistries.BLOCK, id, block);
            registeredBlocks.put(id, block);
            if (entry.climbable()) climbable.add(block);
            if (entry.interactive()) interactive.add(block);

            DynamicBlock.applyShapeData(block, entry.shapes());
            // It copied its base's sounds; where the server said the block sounds otherwise, it
            // wears the server's, for its own player's steps, hits and breaks.
            StandInSounds.builtStandIn(block);
            StandInSounds.wear(entry.id(), block);
            StandInSky.apply(entry.id(), block);

            if (stateIds == StateIds.AT_JOIN) {
                Pandorical.LOGGER.debug("Config phase: registered block {} (base: {}, class: {}, states: {})",
                    entry.id(), entry.baseBlockId(), block.getClass().getSimpleName(),
                    block.getStateDefinition().getPossibleStates().size());
            } else {
                var possibleStates = block.getStateDefinition().getPossibleStates();
                if (entry.stateIds().size() == possibleStates.size()) {
                    for (int i = 0; i < possibleStates.size(); i++) {
                        Block.BLOCK_STATE_REGISTRY.addMapping(possibleStates.get(i), entry.stateIds().get(i));
                    }
                } else {
                    coverStateIdsWithFallback(entry, block.defaultBlockState(),
                        "state count mismatch (server=" + entry.stateIds().size()
                            + ", client=" + possibleStates.size()
                            + ", client properties=" + propertyNames(block)
                            + ", server properties=" + entry.stateProperties() + ")");
                }

                Pandorical.LOGGER.debug("Registered client block: {} (base: {}, states: {}, ids: {})",
                    entry.id(), entry.baseBlockId(), possibleStates.size(), entry.stateIds());
            }
        } catch (Exception e) {
            Pandorical.LOGGER.error(configPhase
                ? "Config phase: failed to register block {}: {}"
                : "Failed to register block {}: {}", entry.id(), e.getMessage(), e);
        }
    }

    /**
     * {@code spec} is "slot" or "slot|asset". Without an equipment asset the renderer lays the
     * item's flat sprite on the wearer.
     */
    private static void applyEquippable(Item.Properties props, String spec) {
        if (spec.isEmpty()) return;

        String[] parts = spec.split("\\|", 2);
        var slot = EquipmentSlot.byName(parts[0]);
        if (slot == null) {
            Pandorical.LOGGER.warn("Unknown equipment slot '{}' — item left unwearable", parts[0]);
            return;
        }

        if (parts.length < 2 || parts[1].isEmpty()) {
            props.equippable(slot);
            return;
        }

        Identifier asset = Identifier.tryParse(parts[1]);
        if (asset == null) {
            props.equippable(slot);
            return;
        }

        props.component(DataComponents.EQUIPPABLE,
            Equippable.builder(slot)
                .setAsset(ResourceKey.create(
                    EquipmentAssets.ROOT_ID, asset))
                .build());
    }

    private static void applyFood(Item.Properties props, String spec) {
        if (spec.isEmpty()) return;

        String[] p = spec.split("\\|");
        // Fewer fields is unreadable; more is a newer server saying more than this client asked for.
        if (p.length < 4) {
            Pandorical.LOGGER.warn("Unreadable food spec '{}' — leaving the item inedible", spec);
            return;
        }

        try {
            var food = new FoodProperties.Builder()
                .nutrition(Integer.parseInt(p[0]))
                .saturationModifier(Float.parseFloat(p[1]));
            if (Boolean.parseBoolean(p[2])) food.alwaysEdible();

            props.food(food.build(), Consumable.builder()
                .consumeSeconds(Float.parseFloat(p[3]))
                .build());
        } catch (RuntimeException e) {
            Pandorical.LOGGER.warn("Unreadable food spec '{}' — leaving the item inedible", spec, e);
        }
    }

    /** A spec without '|', such as an older server's plain "tool", leaves the item plain. */
    private static void applyTool(Item.Properties props, String spec) {
        if (spec.isEmpty() || !spec.contains("|")) return;

        String[] p = spec.split("\\|");
        if (p.length < 9) {
            Pandorical.LOGGER.warn("Unreadable tool spec '{}' — leaving the item plain", spec);
            return;
        }

        try {
            var material = new ToolMaterial(
                TagKey.create(Registries.BLOCK, Identifier.parse(p[1])),
                Integer.parseInt(p[2]),
                Float.parseFloat(p[3]),
                Float.parseFloat(p[4]),
                Integer.parseInt(p[5]),
                TagKey.create(Registries.ITEM, Identifier.parse(p[6])));
            float[] n = new float[p.length - 7];
            for (int i = 0; i < n.length; i++) n[i] = Float.parseFloat(p[7 + i]);

            switch (p[0]) {
                case "axe"     -> props.axe(material, n[0], n[1]);
                case "pickaxe" -> props.pickaxe(material, n[0], n[1]);
                case "shovel"  -> props.shovel(material, n[0], n[1]);
                case "hoe"     -> props.hoe(material, n[0], n[1]);
                case "sword"   -> props.sword(material, n[0], n[1]);
                case "spear"   -> props.spear(material, n[0], n[1], n[2], n[3], n[4], n[5], n[6], n[7], n[8]);
                default -> justfatlard.pandorical.client.ClientNotices.report(
                    justfatlard.pandorical.api.NotUnderstood.TOOL_KIND, p[0]);
            }
        } catch (RuntimeException e) {
            Pandorical.LOGGER.warn("Could not rebuild tool from '{}': {}", spec, e.toString());
        }
    }

    private static void registerItem(SyncContentS2C.ItemEntry entry) {
        try {
            Identifier id = Identifier.tryParse(entry.id());
            if (id == null) {
                Pandorical.LOGGER.warn("Invalid item ID: '{}'", entry.id());
                return;
            }

            if (BuiltInRegistries.ITEM.containsKey(id)) {
                Pandorical.LOGGER.debug("Item '{}' already registered — skipping", entry.id());
                return;
            }

            ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id);
            var props = new Item.Properties().setId(key);

            // Durability and stack size are mutually exclusive in MC
            if (entry.maxDamage() > 0) {
                props.durability(entry.maxDamage());
            } else {
                props.stacksTo(entry.maxStackSize());
            }

            applyEquippable(props, entry.equipSlot());

            applyTool(props, entry.toolType());

            applyFood(props, entry.foodSpec());

            Item item;
            Block block = registeredBlocks.get(id);
            if (block == null) {
                block = BuiltInRegistries.BLOCK.getValue(id);
                if (block == Blocks.AIR) block = null;
            }
            if (block != null) {
                item = new BlockItem(block, props.useBlockDescriptionPrefix());
            } else {
                item = new Item(props);
            }
            registerWithHolder(BuiltInRegistries.ITEM, id, item);

        } catch (Exception e) {
            Pandorical.LOGGER.error("Failed to register item {}: {}", entry.id(), e.getMessage(), e);
        }
    }

    private static Block createBlock(BlockBehaviour.Properties props,
                                     List<Property<?>> stateProps,
                                     Block baseBlock, List<String> rawPropSpecs) {
        // The server's shapes arrive after construction; without this vanilla assumes a full
        // cube and culls neighbouring faces.
        props.noOcclusion();

        Block vanillaShaped = VanillaShapedBlocks.forBase(baseBlock, props);
        if (vanillaShaped != null) return vanillaShaped;

        if (SlabStandIn.fits(baseBlock instanceof SlabBlock, rawPropSpecs)) {
            List<Property<?>> extraProps = new ArrayList<>();
            for (var prop : stateProps) {
                String name = prop.getName();
                if (!name.equals("type") && !name.equals("waterlogged")) {
                    extraProps.add(prop);
                }
            }

            // Even with no extra properties: DynamicBlock#applyShapeData only gives the server's
            // shapes to its own types.
            return DynamicSlabBlock.create(props, extraProps);
        }

        return DynamicBlock.create(props, stateProps);
    }

    // Inert stubs, so Fabric's registry sync accepts ids the client cannot rebuild.

    @SuppressWarnings("unchecked")
    private static int registerEntityTypeStubs(List<String> ids) {
        int count = 0;
        for (String idStr : ids) {
            try {
                Identifier id = Identifier.tryParse(idStr);
                if (id == null) {
                    Pandorical.LOGGER.warn("Config phase: invalid entity type ID: '{}'", idStr);
                    continue;
                }
                var kind = justfatlard.pandorical.client.entitykind.ClientEntityKinds.get(idStr);
                var body = justfatlard.pandorical.client.entitykind.ClientEntityKinds.body(idStr);
                if (BuiltInRegistries.ENTITY_TYPE.containsKey(id)) {
                    // The mod is on this client too (singleplayer, or installed by hand): the real
                    // type and class are here, but nothing gave the type a renderer. Its base's,
                    // or its own body's.
                    if (kind != null) ClientEntityRendererRegistry.mirror(BuiltInRegistries.ENTITY_TYPE.getValue(id), kind.base());
                    if (body != null) ClientEntityRendererRegistry.provideBody(BuiltInRegistries.ENTITY_TYPE.getValue(id));
                    Pandorical.LOGGER.debug("Config phase: entity type '{}' already registered — skipping", idStr);
                    continue;
                }
                ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, id);
                if (body != null) {
                    registerWithHolder(BuiltInRegistries.ENTITY_TYPE, id, bodyStub(key, idStr, body));
                    count++;
                    Pandorical.LOGGER.debug("Config phase: registered {} with its own body", idStr);
                    continue;
                }
                if (kind != null) {
                    registerWithHolder(BuiltInRegistries.ENTITY_TYPE, id, kindStub(key, idStr, kind));
                    count++;
                    Pandorical.LOGGER.debug("Config phase: registered {} standing on {}", idStr,
                        BuiltInRegistries.ENTITY_TYPE.getKey(kind.base()));
                    continue;
                }
                // Runs at spawn, after EntityRenderersS2C delivered the keys. With no key it
                // returns null and vanilla skips the spawn: a type without a renderer must not
                // reach the render dispatcher.
                final String typeIdStr = idStr;
                EntityType<?> stub = EntityType.Builder.of((type, level) -> {
                        String rendererKey = ClientEntityRendererRegistry.getRendererKey(typeIdStr);
                        Pandorical.LOGGER.debug("Stub entity factory: {} rendererKey={}", typeIdStr, rendererKey);
                        if (EntityRendererRegistry.KEY_THROWN_ITEM.equals(rendererKey)) {
                            @SuppressWarnings({"unchecked", "rawtypes"})
                            StubThrownItemEntity thrown = new StubThrownItemEntity((EntityType) type, level);
                            return thrown;
                        }
                        if (EntityRendererRegistry.KEY_INVISIBLE.equals(rendererKey)) {
                            return new StubEntity(type, level);
                        }
                        return null;
                    }, MobCategory.MISC)
                    .noSave().noSummon().sized(0.25F, 0.25F)
                    .clientTrackingRange(4).updateInterval(10)
                    .build(key);
                registerWithHolder(BuiltInRegistries.ENTITY_TYPE, id, stub);
                count++;
                Pandorical.LOGGER.debug("Config phase: registered stub entity type: {}", idStr);
            } catch (Exception e) {
                Pandorical.LOGGER.error("Config phase: failed to register stub entity type {}: {}", idStr, e.getMessage(), e);
            }
        }
        return count;
    }

    /**
     * A registered entity's stand-in: its base's size, range and class, and its base's renderer.
     * The factory asks for the kind at spawn rather than holding the one it was built with, so a
     * stand-in left registered from another server is built as this server says.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static EntityType<?> kindStub(ResourceKey<EntityType<?>> key, String idStr,
            justfatlard.pandorical.client.entitykind.ClientEntityKinds.Kind kind) {
        EntityType<?> base = kind.base();
        var dimensions = base.getDimensions();
        EntityType.Builder builder = EntityType.Builder.of((type, level) -> {
                var now = justfatlard.pandorical.client.entitykind.ClientEntityKinds.get(idStr);
                return now == null ? null : justfatlard.pandorical.client.entitykind.ClientEntityKinds.create(now, type, level);
            }, base.getCategory())
            .sized(dimensions.width(), dimensions.height())
            .eyeHeight(dimensions.eyeHeight())
            .clientTrackingRange(base.clientTrackingRange())
            .updateInterval(base.updateInterval());
        if (base.fireImmune()) builder = builder.fireImmune();
        EntityType<?> stub = builder.build(key);
        ClientEntityRendererRegistry.mirror(stub, base);
        return stub;
    }

    /**
     * A registered entity with its own body: the server's size, range and category, built as one
     * of Pandorical's generic mobs and drawn from its model. Like a kind's, the factory asks for the
     * body at spawn.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static EntityType<?> bodyStub(ResourceKey<EntityType<?>> key, String idStr,
            justfatlard.pandorical.client.entitykind.ClientEntityKinds.Body body) {
        EntityType.Builder builder = EntityType.Builder.of((type, level) -> {
                var now = justfatlard.pandorical.client.entitykind.ClientEntityKinds.body(idStr);
                return now == null ? null : justfatlard.pandorical.client.entitykind.ClientEntityKinds.create(now, type, level);
            }, body.category())
            .sized(body.width(), body.height())
            .eyeHeight(body.eyeHeight())
            .clientTrackingRange(body.trackingRange())
            .updateInterval(body.updateInterval());
        if (body.fireImmune()) builder = builder.fireImmune();
        EntityType<?> stub = builder.build(key);
        ClientEntityRendererRegistry.provideBody(stub);
        return stub;
    }

    private static int registerBlockEntityTypeStubs(List<String> ids) {
        int count = 0;
        for (String idStr : ids) {
            try {
                Identifier id = Identifier.tryParse(idStr);
                if (id == null) {
                    Pandorical.LOGGER.warn("Config phase: invalid block entity type ID: '{}'", idStr);
                    continue;
                }
                if (BuiltInRegistries.BLOCK_ENTITY_TYPE.containsKey(id)) {
                    Pandorical.LOGGER.debug("Config phase: block entity type '{}' already registered — skipping", idStr);
                    continue;
                }
                // Use access-widened constructor: (BlockEntitySupplier, Set<Block>)
                BlockEntityType<?> stub = new BlockEntityType<>((pos, state) -> null, Set.of());
                registerWithHolder(BuiltInRegistries.BLOCK_ENTITY_TYPE, id, stub);
                count++;
                Pandorical.LOGGER.debug("Config phase: registered stub block entity type: {}", idStr);
            } catch (Exception e) {
                Pandorical.LOGGER.error("Config phase: failed to register stub block entity type {}: {}", idStr, e.getMessage(), e);
            }
        }
        return count;
    }

    private static int registerVillagerProfessionStubs(List<String> ids) {
        int count = 0;
        for (String idStr : ids) {
            try {
                Identifier id = Identifier.tryParse(idStr);
                if (id == null) {
                    Pandorical.LOGGER.warn("Config phase: invalid villager profession ID: '{}'", idStr);
                    continue;
                }
                if (BuiltInRegistries.VILLAGER_PROFESSION.containsKey(id)) {
                    Pandorical.LOGGER.debug("Config phase: villager profession '{}' already registered — skipping", idStr);
                    continue;
                }
                VillagerProfession stub = new VillagerProfession(
                    Component.literal(idStr),
                    holder -> false,  // heldJobSite: matches nothing
                    holder -> false,  // acquirableJobSite: matches nothing
                    ImmutableSet.of(),
                    ImmutableSet.of(),
                    null,  // workSound
                    new Int2ObjectOpenHashMap<>()
                );
                registerWithHolder(BuiltInRegistries.VILLAGER_PROFESSION, id, stub);
                count++;
                Pandorical.LOGGER.debug("Config phase: registered stub villager profession: {}", idStr);
            } catch (Exception e) {
                Pandorical.LOGGER.error("Config phase: failed to register stub villager profession {}: {}", idStr, e.getMessage(), e);
            }
        }
        return count;
    }

    private static int registerPoiTypeStubs(List<String> ids) {
        int count = 0;
        for (String idStr : ids) {
            try {
                Identifier id = Identifier.tryParse(idStr);
                if (id == null) {
                    Pandorical.LOGGER.warn("Config phase: invalid POI type ID: '{}'", idStr);
                    continue;
                }
                if (BuiltInRegistries.POINT_OF_INTEREST_TYPE.containsKey(id)) {
                    Pandorical.LOGGER.debug("Config phase: POI type '{}' already registered — skipping", idStr);
                    continue;
                }
                PoiType stub = new PoiType(Set.of(), 0, 0);
                registerWithHolder(BuiltInRegistries.POINT_OF_INTEREST_TYPE, id, stub);
                count++;
                Pandorical.LOGGER.debug("Config phase: registered stub POI type: {}", idStr);
            } catch (Exception e) {
                Pandorical.LOGGER.error("Config phase: failed to register stub POI type {}: {}", idStr, e.getMessage(), e);
            }
        }
        return count;
    }

    @SuppressWarnings("unchecked")
    private static int registerMenuTypeStubs(List<String> ids) {
        int count = 0;
        for (String idStr : ids) {
            try {
                Identifier id = Identifier.tryParse(idStr);
                if (id == null) {
                    Pandorical.LOGGER.warn("Config phase: invalid menu type ID: '{}'", idStr);
                    continue;
                }
                if (BuiltInRegistries.MENU.containsKey(id)) {
                    Pandorical.LOGGER.debug("Config phase: menu type '{}' already registered — skipping", idStr);
                    continue;
                }
                // Use access-widened constructor: (MenuSupplier, FeatureFlagSet)
                MenuType<?> stub = new MenuType<>((syncId, inv) -> null, FeatureFlags.VANILLA_SET);
                registerWithHolder(BuiltInRegistries.MENU, id, stub);
                count++;
                Pandorical.LOGGER.debug("Config phase: registered stub menu type: {}", idStr);
            } catch (Exception e) {
                Pandorical.LOGGER.error("Config phase: failed to register stub menu type {}: {}", idStr, e.getMessage(), e);
            }
        }
        return count;
    }

    private static int registerRecipeBookCategoryStubs(List<String> ids) {
        int count = 0;
        for (String idStr : ids) {
            try {
                Identifier id = Identifier.tryParse(idStr);
                if (id == null) {
                    Pandorical.LOGGER.warn("Config phase: invalid recipe book category ID: '{}'", idStr);
                    continue;
                }
                if (BuiltInRegistries.RECIPE_BOOK_CATEGORY.containsKey(id)) {
                    Pandorical.LOGGER.debug("Config phase: recipe book category '{}' already registered — skipping", idStr);
                    continue;
                }
                RecipeBookCategory stub = new RecipeBookCategory();
                registerWithHolder(BuiltInRegistries.RECIPE_BOOK_CATEGORY, id, stub);
                count++;
                Pandorical.LOGGER.debug("Config phase: registered stub recipe book category: {}", idStr);
            } catch (Exception e) {
                Pandorical.LOGGER.error("Config phase: failed to register stub recipe book category {}: {}", idStr, e.getMessage(), e);
            }
        }
        return count;
    }

    private static final List<Registry<?>> SYNCED_REGISTRIES = List.of(
        BuiltInRegistries.BLOCK,
        BuiltInRegistries.ITEM,
        BuiltInRegistries.ENTITY_TYPE,
        BuiltInRegistries.BLOCK_ENTITY_TYPE,
        BuiltInRegistries.VILLAGER_PROFESSION,
        BuiltInRegistries.POINT_OF_INTEREST_TYPE,
        BuiltInRegistries.MENU,
        BuiltInRegistries.RECIPE_BOOK_CATEGORY);

    private static void unfreezeRegistry(Registry<?> registry) {
        if (registry instanceof MappedRegistry<?> mapped) {
            mapped.frozen = false;
            // freeze() nulled this, and registerWithHolder needs it.
            try {
                var field = MappedRegistry.class.getDeclaredField("unregisteredIntrusiveHolders");
                field.setAccessible(true);
                if (field.get(mapped) == null) {
                    field.set(mapped, new IdentityHashMap<>());
                }
            } catch (Exception e) {
                Pandorical.LOGGER.warn("Could not restore intrusive holder cache for {}", registry, e);
            }
        }
    }

    /**
     * {@code MappedRegistry.freeze} sets {@code frozen} first, then throws "Tags already present
     * before freezing" when tags are bound, so the registry is frozen either way. Do not null
     * {@code allTags} to avoid the throw: an integrated server shares these registries, and its
     * tag sync then fails.
     */
    private static void freezeRegistry(Registry<?> registry) {
        if (registry instanceof MappedRegistry<?> mapped) {
            try {
                mapped.freeze();
            } catch (IllegalStateException e) {
                // Freeze also throws for unbound values, which is a real failure.
                String message = String.valueOf(e.getMessage());
                if (message.contains("Tags already present")) {
                    Pandorical.LOGGER.debug("Registry {} kept its existing tag bindings: {}", registry.key(), message);
                } else {
                    Pandorical.LOGGER.warn("Registry {} did not freeze cleanly: {}", registry.key(), message);
                }
            }
        }
    }

    /** Unfrozen registries need intrusive holders created manually before register(). */
    @SuppressWarnings("unchecked")
    private static <T> void registerWithHolder(Registry<T> registry, Identifier id, T entry) {
        if (registry instanceof MappedRegistry<T> mapped) {
            mapped.createIntrusiveHolder(entry);
        }
        Registry.register(registry, id, entry);
    }

    /** {@code Block.BLOCK_STATE_REGISTRY} is outside Fabric's registry sync. */
    public static void remapBlockStateIds() {
        if (pendingConfigContent == null) return;

        int remapped = 0;
        List<String> stale = new ArrayList<>();
        for (SyncContentS2C.BlockEntry entry : pendingConfigContent.blocks()) {
            try {
                Identifier id = Identifier.tryParse(entry.id());
                if (id == null) {
                    coverStateIdsWithFallback(entry, null, "unparseable block id");
                    continue;
                }

                Block block = BuiltInRegistries.BLOCK.getValue(id);
                if (block == null) {
                    coverStateIdsWithFallback(entry, null, "block missing from client registry");
                    continue;
                }

                var possibleStates = block.getStateDefinition().getPossibleStates();
                if (entry.stateIds().size() != possibleStates.size() && reusedBlocks.contains(id)) {
                    stale.add(entry.id());
                    coverStateIdsWithoutBlame(entry, block.defaultBlockState(),
                        "built for an earlier version of this server (server=" + entry.stateIds().size()
                            + ", client=" + possibleStates.size() + "); a restart rebuilds it");
                    continue;
                }
                if (entry.stateIds().size() != possibleStates.size()) {
                    coverStateIdsWithFallback(entry, block.defaultBlockState(),
                        "state count mismatch (server=" + entry.stateIds().size()
                            + ", client=" + possibleStates.size()
                            + ", client properties=" + propertyNames(block)
                            + ", server properties=" + entry.stateProperties() + ")");
                    continue;
                }

                for (int i = 0; i < possibleStates.size(); i++) {
                    int serverId = entry.stateIds().get(i);
                    Block.BLOCK_STATE_REGISTRY.addMapping(possibleStates.get(i), serverId);
                    remapped++;
                }
            } catch (Exception e) {
                Pandorical.LOGGER.warn("Failed to remap block state IDs for {}: {}", entry.id(), e.getMessage());
                coverStateIdsWithFallback(entry, null, "remap threw: " + e.getMessage());
            }
        }

        sweepUnmappedStateIds(pendingConfigContent.blocks());
        staleBlocks = List.copyOf(stale);

        if (remapped > 0) {
            Pandorical.LOGGER.info("Remapped {} block state IDs to match server", remapped);
        } else {
            Pandorical.LOGGER.info("Block state IDs already match server — no remapping needed");
        }
    }

    /**
     * For server state ids the client could not rebuild: chunk palettes resolve ids through
     * {@code IdMapper.byIdOrThrow}, so an unmapped id fails the chunk decode. Stone, not air, so
     * the result is a wrong block rather than a hole.
     */
    private static BlockState fallbackState() {
        return Blocks.STONE.defaultBlockState();
    }

    /**
     * Tells the player, and through {@link ClientNotices} the server's log, that this game holds
     * blocks from an earlier version of the server. Pink and black blocks say nothing about the
     * cure, and the cure is on the player's side. Waits for the player to exist, as joining can beat it.
     */
    public static void sayIfStale() {
        List<String> stale = staleBlocks;
        Minecraft mc = Minecraft.getInstance();
        if (stale.isEmpty() || mc.player == null) return;
        staleBlocks = List.of();
        for (String id : stale) {
            justfatlard.pandorical.client.ClientNotices.report(
                justfatlard.pandorical.api.NotUnderstood.STALE_BLOCK, id);
        }
        mc.player.sendSystemMessage(net.minecraft.network.chat.Component.literal(
            "This server's mods have changed since you started Minecraft, so " + stale.size()
                + (stale.size() == 1 ? " block draws" : " blocks draw")
                + " wrong until you restart. Quit Minecraft fully and start it again to see them.")
            .withStyle(net.minecraft.ChatFormatting.YELLOW));
    }

    private static String propertyNames(Block block) {
        List<String> names = new ArrayList<>();
        for (var prop : block.getStateDefinition().getProperties()) names.add(prop.getName());
        return names.toString();
    }

    /**
     * A null {@code stand} means {@link #fallbackState()}. Never {@code IdMapper.add}: Fabric's
     * StateIdTracker already added these states, so appending rewrites their reverse id and takes
     * a slot the server may have given another block.
     */
    private static void coverStateIdsWithFallback(SyncContentS2C.BlockEntry entry, BlockState stand, String reason) {
        BlockState state = stand != null ? stand : fallbackState();
        for (int serverId : entry.stateIds()) {
            mapWithoutStealingReverseId(state, serverId);
        }
        Pandorical.LOGGER.error(
            "Block '{}' could not be reproduced on the client ({}) — its {} state ID(s) now decode to {}. "
                + "The block will look wrong but will not corrupt neighbouring blocks. "
                + "Register it through PandoricalApi.content().registerBlock(...) with an explicit base block "
                + "so the client rebuilds the same state definition.",
            entry.id(), reason, entry.stateIds().size(),
            stand != null ? "its own default state" : "minecraft:stone");
    }

    /** As {@link #coverStateIdsWithFallback}, for a block whose mod is not at fault. */
    private static void coverStateIdsWithoutBlame(SyncContentS2C.BlockEntry entry, BlockState stand, String reason) {
        for (int serverId : entry.stateIds()) {
            mapWithoutStealingReverseId(stand, serverId);
        }
        Pandorical.LOGGER.warn("Block '{}' is {}; its {} state ID(s) decode to its own default state until then.",
            entry.id(), reason, entry.stateIds().size());
    }

    /**
     * addMapping writes both directions; re-asserting the original id afterwards restores
     * {@code getId(state)} and leaves the new forward slot. The order matters.
     */
    private static void mapWithoutStealingReverseId(BlockState state, int serverId) {
        int originalId = Block.BLOCK_STATE_REGISTRY.getId(state);
        Block.BLOCK_STATE_REGISTRY.addMapping(state, serverId);
        if (originalId >= 0 && originalId != serverId) {
            Block.BLOCK_STATE_REGISTRY.addMapping(state, originalId);
        }
    }

    private static void sweepUnmappedStateIds(List<SyncContentS2C.BlockEntry> entries) {
        int holes = 0;
        String firstHoleBlock = null;
        for (SyncContentS2C.BlockEntry entry : entries) {
            for (int serverId : entry.stateIds()) {
                if (serverId < 0) continue;
                if (Block.BLOCK_STATE_REGISTRY.byId(serverId) != null) continue;
                mapWithoutStealingReverseId(fallbackState(), serverId);
                holes++;
                if (firstHoleBlock == null) firstHoleBlock = entry.id();
            }
        }
        if (holes > 0) {
            Pandorical.LOGGER.error(
                "Filled {} unmapped server block-state ID(s) with minecraft:stone (first offender: '{}'). "
                    + "Chunks using them would otherwise have decoded to null block states.",
                holes, firstHoleBlock);
        }
    }

}
