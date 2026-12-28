package justfatlard.pandorical.client.entitymodel;

import java.io.Reader;
import java.lang.reflect.Constructor;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import justfatlard.pandorical.Pandorical;
import justfatlard.pandorical.api.NotUnderstood;
import justfatlard.pandorical.client.ClientNotices;
import justfatlard.pandorical.client.renderer.EntityModelHolder;
import justfatlard.pandorical.protocol.EntityModelS2C;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * Entities the server assigned a model to, and the drawing of them.
 *
 * <p>Three hooks, all keyed off the render state: the state carries what was assigned
 * ({@link #extract}); the renderer swaps in the new geometry for that one entity, if there is any;
 * and every model drawn with that state - body, armour, clothes - has the part transforms laid over
 * the pose its animation gave it, each time it is posed ({@link #afterPose}). Nothing about any
 * kind of mob is known here: a part is found by its name or not at all.
 */
public final class ClientEntityModels {
    private ClientEntityModels() {}

    /** What one entity is drawn with, carried on its render state. */
    public record Drawn(@Nullable Identifier id, Map<String, EntityModelDefinition.PartTransform> transforms,
            @Nullable EntityModel<?> model, @Nullable Identifier texture) {}

    private record Assignment(Identifier model, @Nullable Identifier texture, float drawScale) {}

    /** Entity id to its assignment. Ids are not reused within a session. */
    private static final Map<Integer, Assignment> ASSIGNED = new ConcurrentHashMap<>();
    /** Read once each. */
    private static final Map<Identifier, EntityModelDefinition> DEFINITIONS = new HashMap<>();
    /**
     * Models that were missing or unreadable, not looked for again until the resources reload: one
     * asked for before the server's pack arrived is found once the pack is in.
     */
    private static final Set<Identifier> MISSING = new HashSet<>();
    /** New geometry, built per renderer, because it is built into that renderer's model class. */
    private static final Map<LivingEntityRenderer<?, ?, ?>, Map<Identifier, Optional<EntityModel<?>>>> BUILT = new WeakHashMap<>();

    public static void register() {
        ClientPlayNetworking.registerGlobalReceiver(EntityModelS2C.TYPE,
            (payload, context) -> context.client().execute(() -> apply(payload)));
        // The server sends it again when the entity comes back into view.
        ClientEntityEvents.ENTITY_UNLOAD.register((entity, level) -> ASSIGNED.remove(entity.getId()));
        ResourceManagerHelper.get(PackType.CLIENT_RESOURCES).registerReloadListener(new SimpleSynchronousResourceReloadListener() {
            @Override
            public Identifier getFabricId() {
                return Identifier.fromNamespaceAndPath("pandorical", "entity_models");
            }

            @Override
            public void onResourceManagerReload(ResourceManager manager) {
                MISSING.clear();
            }
        });
    }

    public static void apply(EntityModelS2C payload) {
        Identifier model = payload.model().isEmpty() ? null : Identifier.tryParse(payload.model());
        if (model == null) {
            ASSIGNED.remove(payload.entityId());
            return;
        }
        Identifier texture = payload.texture().isEmpty() ? null : Identifier.tryParse(payload.texture());
        ASSIGNED.put(payload.entityId(), new Assignment(model, texture, payload.drawScale()));
    }

    public static @Nullable Identifier assigned(int entityId) {
        Assignment a = ASSIGNED.get(entityId);
        return a == null ? null : a.model();
    }

    /** Everything from the last server, on leaving it. */
    public static void clear() {
        ASSIGNED.clear();
        DEFINITIONS.clear();
        MISSING.clear();
        BUILT.clear();
    }

    /** Where a model's file is: {@code assets/<namespace>/pandorical/entity_models/<path>.json}. */
    public static Identifier file(Identifier model) {
        return Identifier.fromNamespaceAndPath(model.getNamespace(), "pandorical/entity_models/" + model.getPath() + ".json");
    }

    public static @Nullable EntityModelDefinition definition(Identifier model) {
        EntityModelDefinition known = DEFINITIONS.get(model);
        if (known != null) return known;
        if (MISSING.contains(model)) return null;
        var resource = Minecraft.getInstance().getResourceManager().getResource(file(model));
        if (resource.isEmpty()) {
            MISSING.add(model);
            ClientNotices.report(NotUnderstood.ENTITY_MODEL, model.toString());
            return null;
        }
        try (Reader reader = resource.get().openAsReader()) {
            JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
            EntityModelDefinition definition = EntityModelDefinition.parse(json);
            DEFINITIONS.put(model, definition);
            return definition;
        } catch (Exception e) {
            MISSING.add(model);
            Pandorical.LOGGER.warn("Entity model {} could not be read: {}", model, e.getMessage());
            ClientNotices.report(NotUnderstood.ENTITY_MODEL, model.toString());
            return null;
        }
    }

    /**
     * At the end of every living entity's render state, after the game's own: an assigned entity
     * carries what it is drawn with, and is drawn at its draw scale. Written every time, null
     * included, because render states are pooled and reused.
     */
    public static void extract(LivingEntityRenderer<?, ?, ?> renderer, LivingEntity entity, LivingEntityRenderState state) {
        EntityModelHolder holder = (EntityModelHolder) state;
        holder.pandorical$setEntityModel(null);
        Assignment a = ASSIGNED.isEmpty() ? null : ASSIGNED.get(entity.getId());
        // A disguise's stand-in carries its entity's id, and is drawn as itself, not in the entity's model.
        if (a != null && ClientDisguises.isBody(entity)) a = null;
        if (a == null) {
            extractKind(renderer, entity, state, holder);
            return;
        }
        EntityModelDefinition definition = definition(a.model());
        if (definition == null) return;
        EntityModel<?> model = null;
        if (definition.geometry() != null) {
            model = built(renderer, a.model(), definition);
            // Geometry its renderer cannot animate is not drawn at all: the entity stays as it was.
            if (model == null) return;
        } else if (definition.adds()) {
            model = grown(renderer, a.model(), definition, entity);
        }
        Identifier texture = a.texture() != null ? a.texture() : definition.texture();
        holder.pandorical$setEntityModel(new Drawn(a.model(), definition.transforms(), model, texture));
        state.scale *= a.drawScale();
    }

    /**
     * A registered entity with nothing assigned to it alone: dressed as its type says. A skin with
     * no model draws the base's own geometry in it.
     */
    private static void extractKind(LivingEntityRenderer<?, ?, ?> renderer, LivingEntity entity,
            LivingEntityRenderState state, EntityModelHolder holder) {
        var kind = justfatlard.pandorical.client.entitykind.ClientEntityKinds.of(entity.getType());
        if (kind == null) return;
        Identifier texture = kind.textureFor(entity);
        EntityModel<?> model = null;
        Map<String, EntityModelDefinition.PartTransform> transforms = Map.of();
        if (kind.model() != null) {
            EntityModelDefinition definition = definition(kind.model());
            if (definition != null) {
                if (definition.geometry() != null) model = built(renderer, kind.model(), definition);
                transforms = definition.transforms();
                if (texture == null) texture = definition.texture();
            }
        }
        if (model == null && transforms.isEmpty() && texture == null) return;
        holder.pandorical$setEntityModel(new Drawn(kind.model(), transforms, model, texture));
        state.scale *= kind.drawScale();
        // The game draws most babies small through a baby model's own geometry, which a type's
        // geometry replaces: without this a pup is drawn its parent's size. Its age scale is the
        // share the game itself gives the baby's hitbox.
        if (model != null && entity.isBaby()) state.scale *= entity.getAgeScale();
    }

    /**
     * The geometry built into a fresh instance of the class the renderer draws with, so the game's
     * animation for that class poses it. Null, said once, when that class will not take it: it
     * needs a constructor taking only the root part, and finds every part it wants by name.
     */
    private static @Nullable EntityModel<?> built(LivingEntityRenderer<?, ?, ?> renderer, Identifier id,
            EntityModelDefinition definition) {
        return BUILT.computeIfAbsent(renderer, r -> new HashMap<>()).computeIfAbsent(id, key -> {
            Class<?> type = renderer.getModel().getClass();
            ModelPart root = definition.geometry().bakeRoot();
            try {
                Constructor<?> constructor = type.getConstructor(ModelPart.class);
                return Optional.of((EntityModel<?>) constructor.newInstance(root));
            } catch (ReflectiveOperationException | RuntimeException e) {
                Throwable cause = e.getCause() != null ? e.getCause() : e;
                Pandorical.LOGGER.warn("Entity model {} cannot stand in for {}: {}", id, type.getSimpleName(), cause.toString());
                ClientNotices.report(NotUnderstood.ENTITY_MODEL, id + " on " + type.getSimpleName());
                return Optional.empty();
            }
        }).orElse(null);
    }

    /** An own body with parts added to it for this one entity, moving as the body does. Null until that body's model has arrived, and for an entity whose model is the game's. */
    private static @Nullable EntityModel<?> grown(LivingEntityRenderer<?, ?, ?> renderer, Identifier id,
            EntityModelDefinition added, LivingEntity entity) {
        var body = justfatlard.pandorical.client.entitykind.ClientEntityKinds.bodyOf(entity.getType());
        EntityModelDefinition own = body == null ? null : definition(body.model());
        if (own == null || own.geometry() == null) return null;
        return BUILT.computeIfAbsent(renderer, r -> new HashMap<>()).computeIfAbsent(id, key -> {
            try {
                return Optional.of(new justfatlard.pandorical.client.entitykind.BodyModel(own.with(added).geometry().bakeRoot(), own.motion()));
            } catch (RuntimeException e) {
                Pandorical.LOGGER.warn("Entity model {} cannot be added to {}: {}", id, body.model(), e.toString());
                ClientNotices.report(NotUnderstood.ENTITY_MODEL, id + " on " + body.model());
                return Optional.empty();
            }
        }).orElse(null);
    }

    public static @Nullable Drawn drawn(Object state) {
        return state instanceof EntityModelHolder holder ? holder.pandorical$getEntityModel() : null;
    }

    /** After a model is posed for a state: that state's part transforms, over the pose. */
    public static void afterPose(Model<?> model, Object state) {
        Drawn drawn = drawn(state);
        if (drawn == null || drawn.transforms().isEmpty()) return;
        ModelPart root = model.root();
        for (Map.Entry<String, EntityModelDefinition.PartTransform> entry : drawn.transforms().entrySet()) {
            if (root.hasChild(entry.getKey())) entry.getValue().apply(root.getChild(entry.getKey()));
        }
    }

    /**
     * A held item is drawn at its own size on a resized arm, as it would be on the arm's owner
     * unchanged: the arm's transform scale taken back off. Called in the item's frame, which is the
     * arm's turned a quarter about x and a half about y, so the arm's length (y) is the item's z.
     */
    public static void heldItem(Object state, HumanoidArm arm, PoseStack poseStack) {
        Drawn drawn = drawn(state);
        if (drawn == null) return;
        EntityModelDefinition.PartTransform t = drawn.transforms().get(arm == HumanoidArm.RIGHT ? "right_arm" : "left_arm");
        if (t == null) return;
        poseStack.scale(1F / t.sx(), 1F / t.sz(), 1F / t.sy());
    }
}
