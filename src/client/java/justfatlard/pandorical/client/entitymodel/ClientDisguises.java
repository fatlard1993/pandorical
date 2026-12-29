package justfatlard.pandorical.client.entitymodel;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import justfatlard.pandorical.Pandorical;
import justfatlard.pandorical.client.mixin.LivingEntityBodyAccessor;
import justfatlard.pandorical.protocol.EntityDisguiseS2C;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * Entities the server disguised, and the stand-in drawn for each: a mob of the disguise's kind, never
 * added to the level or ticked, put where the entity is and posed as it is before every frame. It
 * shares the entity's walk and swing, so it steps and strikes when the entity does, and carries the
 * entity's id, so whatever else Pandorical draws by id (an orientation, an overlay) still applies.
 */
public final class ClientDisguises {
	private ClientDisguises() {}

	private record Body(EntityType<?> type, LivingEntity entity) {}

	/** Entity id to the kind it is drawn as. */
	private static final Map<Integer, EntityType<?>> DISGUISED = new ConcurrentHashMap<>();
	/** Entity id to its stand-in; touched only on the render thread. */
	private static final Map<Integer, Body> BODIES = new HashMap<>();
	/** Kinds that could not stand in (not living, or failed to build): said once, then drawn as themselves. */
	private static final Set<EntityType<?>> REFUSED = new HashSet<>();

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(EntityDisguiseS2C.TYPE,
			(payload, context) -> context.client().execute(() -> apply(payload)));
		// The server sends it again when the entity comes back into view.
		ClientEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			DISGUISED.remove(entity.getId());
			Body body = BODIES.get(entity.getId());
			if (body != null && body.entity() != entity) BODIES.remove(entity.getId());
		});
	}

	public static void apply(EntityDisguiseS2C payload) {
		Identifier id = payload.mob().isEmpty() ? null : Identifier.tryParse(payload.mob());
		EntityType<?> as = id == null ? null : BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
		if (as == null) DISGUISED.remove(payload.entityId());
		else DISGUISED.put(payload.entityId(), as);
	}

	/** The kind the entity is drawn as, or null. */
	public static @Nullable EntityType<?> disguise(int entityId) {
		return DISGUISED.get(entityId);
	}

	/** Everything from the last server, on leaving it. */
	public static void clear() {
		DISGUISED.clear();
		BODIES.clear();
		REFUSED.clear();
	}

	/** Whether this is a stand-in, drawn for another entity: no model of that entity's is laid over it. */
	public static boolean isBody(Entity entity) {
		Body body = BODIES.isEmpty() ? null : BODIES.get(entity.getId());
		return body != null && body.entity() == entity;
	}

	/** The stand-in to draw for this entity, posed as it is now, or null to draw the entity itself. */
	public static @Nullable LivingEntity body(Entity entity) {
		// The game draws the player whose game this is from a player's own state, and stops at a mob's.
		if (DISGUISED.isEmpty() || !(entity instanceof LivingEntity living) || entity instanceof LocalPlayer) return null;
		EntityType<?> as = DISGUISED.get(entity.getId());
		if (as == null || REFUSED.contains(as)) return null;
		Body body = BODIES.get(entity.getId());
		if (body == null || body.type() != as || body.entity().level() != entity.level()) {
			LivingEntity made = make(as, living);
			if (made == null) return null;
			body = new Body(as, made);
			BODIES.put(entity.getId(), body);
		}
		follow(body.entity(), living);
		return body.entity();
	}

	private static @Nullable LivingEntity make(EntityType<?> as, LivingEntity entity) {
		try {
			if (as.create(entity.level(), EntitySpawnReason.LOAD) instanceof LivingEntity made) {
				made.setId(entity.getId());
				LivingEntityBodyAccessor body = (LivingEntityBodyAccessor) made;
				body.pandorical$setWalkAnimation(entity.walkAnimation);
				body.pandorical$setSwingState(((LivingEntityBodyAccessor) entity).pandorical$swingState());
				return made;
			}
			Pandorical.LOGGER.warn("An entity cannot be drawn as {}: it is not a living kind", EntityType.getKey(as));
		} catch (RuntimeException e) {
			Pandorical.LOGGER.warn("An entity cannot be drawn as {}: {}", EntityType.getKey(as), e.toString());
		}
		REFUSED.add(as);
		return null;
	}

	/** Where the entity is and was, which way it faces and looks, how it stands, whether it burns, and what it holds and wears. */
	private static void follow(LivingEntity body, LivingEntity entity) {
		body.setPos(entity.getX(), entity.getY(), entity.getZ());
		body.xo = entity.xo;
		body.yo = entity.yo;
		body.zo = entity.zo;
		body.xOld = entity.xOld;
		body.yOld = entity.yOld;
		body.zOld = entity.zOld;
		body.setYRot(entity.getYRot());
		body.yRotO = entity.yRotO;
		body.setXRot(entity.getXRot());
		body.xRotO = entity.xRotO;
		body.yBodyRot = entity.yBodyRot;
		body.yBodyRotO = entity.yBodyRotO;
		body.yHeadRot = entity.yHeadRot;
		body.yHeadRotO = entity.yHeadRotO;
		body.tickCount = entity.tickCount;
		body.hurtTime = entity.hurtTime;
		body.deathTime = entity.deathTime;
		body.setOnGround(entity.onGround());
		body.setPose(entity.getPose());
		body.setInvisible(entity.isInvisible());
		body.setSharedFlagOnFire(entity.isOnFire());
		body.setCustomName(entity.hasCustomName() ? entity.getCustomName() : entity.getDisplayName());
		body.setCustomNameVisible(entity.isCustomNameVisible() || entity.shouldShowName());
		for (EquipmentSlot slot : EquipmentSlot.VALUES) {
			ItemStack worn = entity.getItemBySlot(slot);
			if (body.getItemBySlot(slot) != worn) body.setItemSlot(slot, worn);
		}
	}
}
