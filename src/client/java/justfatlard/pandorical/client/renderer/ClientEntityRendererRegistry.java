package justfatlard.pandorical.client.renderer;

import justfatlard.pandorical.client.entitykind.BodyRenderer;

import justfatlard.pandorical.Pandorical;
import justfatlard.pandorical.api.NotUnderstood;
import justfatlard.pandorical.client.ClientNotices;
import justfatlard.pandorical.api.EntityRendererRegistry;
import justfatlard.pandorical.protocol.EntityRenderersS2C;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import java.util.HashMap;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
/**
 * Renderers for entity types the server names at join. The client registry of renderers is frozen
 * by then, so these are kept here and added to what {@link EntityRenderers#createEntityRenderers}
 * builds (EntityRenderersAddedMixin), which the dispatcher calls again on every reload.
 */
@Environment(EnvType.CLIENT)
public final class ClientEntityRendererRegistry {
    private ClientEntityRendererRegistry() {}

    private static final Set<String> registeredTypes = ConcurrentHashMap.newKeySet();

    /** Read by the stub EntityTypes at spawn, long after this packet, to pick the client entity. */
    private static final Map<String, String> rendererKeys = new ConcurrentHashMap<>();

    public static String getRendererKey(String typeId) {
        return rendererKeys.get(typeId);
    }

    private static final Map<EntityType<?>, EntityRendererProvider<?>> ADDED = new ConcurrentHashMap<>();

    /** Ours, else vanilla's. */
    private static EntityRendererProvider<?> provider(EntityType<?> type) {
        EntityRendererProvider<?> added = ADDED.get(type);
        return added != null ? added : BuiltInClientRegistries.ENTITY_RENDERER.getValue(BuiltInRegistries.ENTITY_TYPE.getKey(type));
    }

    /** What the dispatcher builds, with ours in place of or beside vanilla's. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static Map<EntityType<?>, EntityRenderer<?, ?>> withAdded(Map<EntityType<?>, EntityRenderer<?, ?>> built,
            EntityRendererProvider.Context context) {
        if (ADDED.isEmpty()) return built;
        Map<EntityType<?>, EntityRenderer<?, ?>> all = new HashMap<>(built);
        ADDED.forEach((type, provider) -> {
            try {
                all.put(type, ((EntityRendererProvider) provider).create(context));
            } catch (RuntimeException e) {
                Pandorical.LOGGER.error("[pandorical] Could not make the renderer for {}", BuiltInRegistries.ENTITY_TYPE.getKey(type), e);
            }
        });
        return Map.copyOf(all);
    }

    /** Render thread only. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void applyRenderers(EntityRenderersS2C packet) {
        boolean addedAny = false;

        for (Map.Entry<String, String> entry : packet.renderers().entrySet()) {
            String typeId = entry.getKey();
            String rendererKey = entry.getValue();

            rendererKeys.put(typeId, rendererKey);

            if (registeredTypes.contains(typeId)) {
                Pandorical.LOGGER.debug("[pandorical] Skipping already-registered entity renderer for '{}'", typeId);
                continue;
            }

            Identifier id = Identifier.tryParse(typeId);
            if (id == null) {
                Pandorical.LOGGER.warn("[pandorical] Ignoring invalid entity type id: '{}'", typeId);
                continue;
            }

            if (!BuiltInRegistries.ENTITY_TYPE.containsKey(id)) {
                Pandorical.LOGGER.warn("[pandorical] Unknown entity type '{}' — cannot register renderer", typeId);
                continue;
            }

            EntityType<?> entityType = BuiltInRegistries.ENTITY_TYPE.getValue(id);
            EntityRendererProvider<?> providerFactory = resolveProvider(rendererKey);
            if (providerFactory == null) {
                ClientNotices.report(NotUnderstood.RENDERER_KEY, rendererKey);
                continue;
            }

            ADDED.put(entityType, providerFactory);
            registeredTypes.add(typeId);
            addedAny = true;
            Pandorical.LOGGER.debug("[pandorical] Registered client renderer '{}' for entity type '{}'",
                rendererKey, typeId);
        }

        // The dispatcher copies PROVIDERS at resource reload, which usually runs before this
        // packet after a join; without a rebuild the new types render with a null renderer (NPE).
        if (addedAny) {
            Minecraft mc = Minecraft.getInstance();
            mc.getEntityRenderDispatcher().onResourceManagerReload(mc.getResourceManager());
            Pandorical.LOGGER.debug("[pandorical] Rebuilt entity renderer dispatcher for synced types");
        }
    }

    /**
     * Draw a registered entity's stand-in with its base's renderer. Rebuilt on the render thread,
     * because the dispatcher copied the providers when resources last loaded.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void mirror(EntityType<?> stub, EntityType<?> base) {
        EntityRendererProvider<?> provider = provider(base);
        if (provider == null) {
            Pandorical.LOGGER.warn("[pandorical] {} has no renderer to stand {} in with",
                BuiltInRegistries.ENTITY_TYPE.getKey(base), BuiltInRegistries.ENTITY_TYPE.getKey(stub));
            return;
        }
        if (ADDED.get(stub) == provider) return;
        ADDED.put(stub, provider);
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> mc.getEntityRenderDispatcher().onResourceManagerReload(mc.getResourceManager()));
    }

    /**
     * Draw a registered entity with its own body with {@link BodyRenderer}. Rebuilt on the render
     * thread, like {@link #mirror}.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void provideBody(EntityType<?> type) {
        if (ADDED.get(type) instanceof BodyProvider) return;
        ADDED.put(type, new BodyProvider(type));
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> mc.getEntityRenderDispatcher().onResourceManagerReload(mc.getResourceManager()));
    }

    /** A provider that is known for one, so a second provideBody does not rebuild every renderer for nothing. */
    @SuppressWarnings({"rawtypes"})
    private record BodyProvider(EntityType<?> type) implements EntityRendererProvider {
        @Override
        public net.minecraft.client.renderer.entity.EntityRenderer create(EntityRendererProvider.Context context) {
            return new BodyRenderer(context, type);
        }
    }

    public static void reset() {
        registeredTypes.clear();
        rendererKeys.clear();
        // Not ADDED: a type's renderer stays until the game closes, as vanilla's do.
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static EntityRendererProvider<?> resolveProvider(String key) {
        return switch (key) {
            case EntityRendererRegistry.KEY_THROWN_ITEM ->
                // Raw: T extends Entity & ItemSupplier has no wildcard form.
                (EntityRendererProvider) ctx -> new ThrownItemRenderer(ctx);
            case EntityRendererRegistry.KEY_INVISIBLE ->
                (EntityRendererProvider) ctx -> new NoopRenderer<>(ctx);
            default -> null;
        };
    }
}
