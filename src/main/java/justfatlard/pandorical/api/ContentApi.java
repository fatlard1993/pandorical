package justfatlard.pandorical.api;

import net.minecraft.server.level.ServerPlayer;

/** Custom blocks, items and assets, synced to Pandorical clients on join. */
public interface ContentApi {
    /**
     * Declare a block for client sync, during onInitialize. The server-side block must still be
     * registered with vanilla's {@code Registry.register()}.
     */
    void registerBlock(String id, BlockRegistration registration);

    /** Same contract as {@link #registerBlock}, for items. */
    void registerItem(String id, ItemRegistration registration);

    /**
     * Declare an entity for client sync, during onInitialize, after registering its type with
     * vanilla's {@code Registry.register()}. Pandorical clients build it from its own model, or as
     * the vanilla mob it is based on; see {@link EntityRegistration} for which, and what each asks
     * of its class.
     */
    void registerEntity(net.minecraft.world.entity.EntityType<?> type, EntityRegistration registration);

    /** @param path from the pack root, e.g. {@code "assets/big-boats/models/block/helm.json"} */
    void registerAsset(String path, byte[] data);

    /** What was registered at {@code path}, by {@link #registerAsset} or {@link #registerModAssets}. */
    java.util.Optional<byte[]> asset(String path);

    /** Register every file under the mod's {@code assets/<modId>/} on the classpath. */
    void registerModAssets(String modId);

    /**
     * Track a namespace's registry entries for sync. Done for you by registerBlock, registerItem
     * and registerModAssets; call it for a mod that registers straight into Minecraft's
     * registries.
     */
    void registerServerOnlyNamespace(String namespace);

    /**
     * Rails are track a bridge is built of. Every rail holds players up: two pixels of deck on a
     * flat one, steps on a slope; players only, carts and mobs are unaffected. And a rail needs
     * nothing under it, so the client predicts a rail laid out over a drop as landing, the way
     * the server, which must let rails stand alone itself, will lay it. Synced to clients with
     * the rest of the content.
     */
    void solidRails();

    /**
     * Override a vanilla item's name, texture or model for Pandorical clients. Served above
     * vanilla's resources; vanilla clients are unaffected. Name overrides in one namespace merge
     * into a single lang file.
     *
     * @param vanillaItemId full item ID, e.g. "minecraft:rabbit_hide"
     */
    void overrideVanillaItem(String vanillaItemId, VanillaItemOverride override);
}
