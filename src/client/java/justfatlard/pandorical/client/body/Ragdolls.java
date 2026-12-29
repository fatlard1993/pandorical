package justfatlard.pandorical.client.body;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.mojang.blaze3d.vertex.PoseStack;
import justfatlard.pandorical.Pandorical;
import justfatlard.pandorical.client.mixin.FlipDegreesInvoker;
import justfatlard.pandorical.client.mixin.ModelPartChildrenAccessor;
import justfatlard.pandorical.protocol.DrawnInsteadS2C;
import justfatlard.pandorical.protocol.RagdollS2C;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelSubmitContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * The dying drawn limp. Each is a copy of how the entity looked as it died, thrown by {@link Ragdoll}
 * and drawn by the entity's own renderer, so it wears what the entity wore; the entity itself is not
 * drawn once its body falls. Also the blocks a figure is drawn in place of.
 */
public final class Ragdolls {
	private Ragdolls() {}

	/** At a mob farm, the oldest goes when another falls. */
	private static final int MOST = 24;
	/** Nearer than this to the eye, a body is all the player would see: their own, as it leaves them. */
	private static final double TOO_NEAR = 0.8;

	/** What a frame draws a render state as, carried on the state to where its model is posed. */
	public record Drawn(Ragdoll ragdoll, float partial) {
		public float shown() { return ragdoll.shown(partial); }
	}

	/** @param dying the very entity: a player who respawns has the same id, and is another */
	private record Falling(LivingEntity dying, ClientLevel level, LivingEntityRenderState state, Ragdoll ragdoll,
		@Nullable BlockPos leaves, int figure) {}

	private static final List<Falling> FALLING = new ArrayList<>();
	/** Block to the entity drawn in place of what stands there. */
	private static final Map<BlockPos, Integer> INSTEAD = new HashMap<>();

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(RagdollS2C.TYPE,
			(payload, context) -> context.client().execute(() -> begin(payload)));
		ClientPlayNetworking.registerGlobalReceiver(DrawnInsteadS2C.TYPE,
			(payload, context) -> context.client().execute(() -> INSTEAD.put(payload.pos(), payload.entityId())));
		ClientEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (!INSTEAD.isEmpty()) INSTEAD.values().removeIf(id -> id == entity.getId());
		});
		ClientTickEvents.END_CLIENT_TICK.register(Ragdolls::tick);
		LevelRenderEvents.COLLECT_SUBMITS.register(Ragdolls::draw);
	}

	public static void clear() {
		FALLING.clear();
		INSTEAD.clear();
	}

	public static int falling() {
		return FALLING.size();
	}

	/** Whether this is a figure drawn in place of a block. */
	public static boolean lies(Entity entity) {
		return !INSTEAD.isEmpty() && INSTEAD.containsValue(entity.getId());
	}

	/** Whether this entity's body has left it, or it is the figure a body has yet to come to rest as. */
	public static boolean hidden(Entity entity) {
		if (FALLING.isEmpty()) return false;
		for (Falling one : FALLING) {
			if (one.dying == entity || one.level == entity.level() && one.figure != 0 && one.figure == entity.getId()) return true;
		}
		return false;
	}

	/** Whether this one falls, or has fallen, limp: the game's puff of smoke is not for it. */
	public static boolean fell(Entity entity) {
		for (Falling one : FALLING) if (one.dying == entity) return true;
		return false;
	}

	/** Whether something else is drawn in place of the block entity here. */
	public static boolean covered(net.minecraft.world.level.@Nullable Level level, BlockPos pos) {
		for (Falling one : FALLING) if (one.level == level && pos.equals(one.leaves)) return true;
		if (INSTEAD.isEmpty() || level == null) return false;
		Integer id = INSTEAD.get(pos);
		return id != null && level.getEntity(id) != null;
	}

	private static void begin(RagdollS2C payload) {
		Minecraft client = Minecraft.getInstance();
		if (client.level == null || !(client.level.getEntity(payload.entityId()) instanceof LivingEntity dying)) return;
		FALLING.removeIf(one -> one.dying == dying);
		LivingEntityRenderState state = look(client, dying);
		if (state == null) return;

		float height = dying.getBbHeight();
		float width = dying.getBbWidth();
		// A figure that stands is as thin as its trunk lying down; anything squat is as deep as it is wide.
		Vector3f size = new Vector3f(width * 0.85F, height, height > width * 1.5F ? width * 0.42F : width * 0.85F);
		if (dying.hasPose(Pose.SLEEPING) || height < 0.3F) {
			size.set(0.5F, 1.8F * dying.getScale(), 0.25F);
		}
		BodyShape measured = measure(client, state);
		BodyShape shape = measured != null ? measured : BodyShape.box(size);
		Quaternionf turn = new Quaternionf().rotationY((float) Math.toRadians(180.0 - dying.yBodyRot));
		Ragdoll.Rest rest = payload.rest().map(at -> rest(client, at, shape.middle())).orElse(null);
		Vec3 push = payload.push();
		Ragdoll ragdoll = new Ragdoll(new Vector3d(dying.getX(), dying.getY() + 0.01, dying.getZ()), turn, shape,
			new Vector3d(push.x, push.y, push.z), rest, payload.entityId() * 31L + 7L);
		if (FALLING.size() >= MOST) FALLING.removeFirst();
		FALLING.add(new Falling(dying, client.level, state, ragdoll,
			payload.leaves().orElse(null), payload.rest().map(RagdollS2C.Rest::figureId).orElse(0)));
	}

	/** The turn the game's renderer gives the figure: toppled if it is a dead one, and otherwise asleep with no bed under it. */
	private static Ragdoll.Rest rest(Minecraft client, RagdollS2C.Rest at, Vector3f shapeMiddle) {
		Quaternionf turn = client.level.getEntity(at.figureId()) instanceof LivingEntity figure && figure.isDeadOrDying()
				&& client.getEntityRenderDispatcher().getRenderer(figure) instanceof LivingEntityRenderer<?, ?, ?> renderer
			? new Quaternionf().rotationY((float) Math.toRadians(180F - at.yaw()))
				.rotateZ((float) Math.toRadians(((FlipDegreesInvoker) renderer).pandorical$flipDegrees()))
			: new Quaternionf().rotationY((float) Math.toRadians(at.yaw()))
				.rotateZ((float) (Math.PI / 2)).rotateY((float) (Math.PI * 1.5));
		Vector3f middle = turn.transform(new Vector3f(shapeMiddle));
		return new Ragdoll.Rest(new Vector3d(at.feet().x + middle.x, at.feet().y + middle.y, at.feet().z + middle.z), turn);
	}

	/** How it looks as it dies, standing straight and facing nowhere: its turn is the ragdoll's. */
	private static @Nullable LivingEntityRenderState look(Minecraft client, LivingEntity dying) {
		try {
			if (!(client.getEntityRenderDispatcher().extractEntity(dying, 1F) instanceof LivingEntityRenderState state)) return null;
			state.bodyRot = 180F;
			state.deathTime = 0F;
			state.hasRedOverlay = false;
			state.pose = Pose.STANDING;
			state.bedOrientation = null;
			state.isAutoSpinAttack = false;
			state.nameTag = null;
			state.scoreText = null;
			state.leashStates = null;
			state.displayFireAnimation = false;
			state.shadowPieces.clear();
			if (state instanceof HumanoidRenderState humanoid) {
				humanoid.swimAmount = 0F;
				humanoid.isFallFlying = false;
				humanoid.isCrouching = false;
				humanoid.isPassenger = false;
				humanoid.isUsingItem = false;
			}
			return state;
		} catch (RuntimeException e) {
			Pandorical.LOGGER.warn("{} cannot be drawn limp: {}", dying.getType(), e.toString());
			return null;
		}
	}

	/** What this creature would fall as, or null where it can only fall as a plain box. */
	public static @Nullable BodyShape measured(LivingEntity one) {
		Minecraft client = Minecraft.getInstance();
		LivingEntityRenderState state = look(client, one);
		return state == null ? null : measure(client, state);
	}

	private static BodyShape.@Nullable Measure measuring;

	/** Its renderer goes through the motions of drawing it, to nowhere, for the model it picks and how it stands. */
	private static @Nullable BodyShape measure(Minecraft client, LivingEntityRenderState state) {
		BodyShape.Measure measure = new BodyShape.Measure();
		measuring = measure;
		try {
			submit(client, state, new PoseStack(), NOWHERE, new net.minecraft.client.renderer.state.level.CameraRenderState());
			return measure.shape();
		} catch (RuntimeException e) {
			Pandorical.LOGGER.warn("{} cannot be measured, and falls as a plain box: {}", state.entityType, e.toString());
			return null;
		} finally {
			measuring = null;
		}
	}

	private static final SubmitNodeCollector NOWHERE = (SubmitNodeCollector) java.lang.reflect.Proxy.newProxyInstance(
		Ragdolls.class.getClassLoader(), new Class<?>[] {SubmitNodeCollector.class},
		(self, method, args) -> method.getReturnType().isInstance(self) ? self : null);

	/** A renderer's model as it is about to be drawn, for a body being measured. */
	public static void posed(Model<?> model, PoseStack poses) {
		if (measuring == null) return;
		poses.pushPose();
		gather(measuring, model.root(), "", poses);
		poses.popPose();
	}

	/** The same walk as {@link #hang}, so each limb is found by the name it is swung by. */
	private static void gather(BodyShape.Measure measure, ModelPart part, String path, PoseStack poses) {
		if (!part.visible) return;
		poses.pushPose();
		part.translateAndRotate(poses);
		if (!part.skipDraw) corners(part, poses.last().pose(), measure.trunk);
		for (Map.Entry<String, ModelPart> entry : ((ModelPartChildrenAccessor) (Object) part).pandorical$children().entrySet()) {
			ModelPart child = entry.getValue();
			String name = path + "/" + entry.getKey();
			Ragdoll.Kind kind = kind(entry.getKey());
			if (kind == null) {
				gather(measure, child, name, poses);
				continue;
			}
			if (!child.visible) continue;
			List<Vector3f> corners = new ArrayList<>();
			var hanging = child.getInitialPose();
			limbCorners(child, new PoseStack(), corners);
			measure.joint(name, kind, new BodyShape.Joint(new org.joml.Matrix4f(poses.last().pose()),
				new Vector3f(child.x, child.y, child.z).div(16F), new Vector3f(hanging.xRot(), hanging.yRot(), hanging.zRot()),
				new Vector3f(child.xScale, child.yScale, child.zScale), corners));
		}
		poses.popPose();
	}

	private static void limbCorners(ModelPart limb, PoseStack poses, List<Vector3f> into) {
		if (!limb.skipDraw) corners(limb, poses.last().pose(), into);
		for (ModelPart child : ((ModelPartChildrenAccessor) (Object) limb).pandorical$children().values()) {
			if (!child.visible) continue;
			poses.pushPose();
			child.translateAndRotate(poses);
			limbCorners(child, poses, into);
			poses.popPose();
		}
	}

	private static void corners(ModelPart part, org.joml.Matrix4f pose, List<Vector3f> into) {
		for (ModelPart.Cube cube : ((ModelPartChildrenAccessor) (Object) part).pandorical$cubes()) {
			for (int i = 0; i < 8; i++) {
				into.add(pose.transformPosition(new Vector3f((i & 1) == 0 ? cube.minX : cube.maxX, (i & 2) == 0 ? cube.minY : cube.maxY,
					(i & 4) == 0 ? cube.minZ : cube.maxZ).div(16F)));
			}
		}
	}

	private static void tick(Minecraft client) {
		if (FALLING.isEmpty() || client.isPaused()) return;
		Iterator<Falling> each = FALLING.iterator();
		while (each.hasNext()) {
			Falling one = each.next();
			if (one.level != client.level) {
				each.remove();
				continue;
			}
			boolean wasFading = one.ragdoll.fading();
			Vector3d middle = one.ragdoll.middle(1F);
			BlockPos in = BlockPos.containing(middle.x, middle.y, middle.z);
			one.ragdoll.tick(new Blocks(one.level, one.leaves), !one.level.getFluidState(in).isEmpty());
			if (one.ragdoll.fading() && !wasFading) puff(one, middle);
			if (one.ragdoll.done()) each.remove();
		}
	}

	private static void puff(Falling one, Vector3d middle) {
		var random = one.level.getRandom();
		for (int i = 0; i < 12; i++) {
			one.level.addParticle(ParticleTypes.POOF, middle.x + (random.nextDouble() - 0.5) * 1.4, middle.y + random.nextDouble() * 0.3,
				middle.z + (random.nextDouble() - 0.5) * 1.4, random.nextGaussian() * 0.02, random.nextGaussian() * 0.02, random.nextGaussian() * 0.02);
		}
	}

	/** The solid parts of the blocks a point passes, one way at a time: down and up first, so a floor is a floor. */
	private record Blocks(ClientLevel level, @Nullable BlockPos but) implements Ragdoll.Ground {
		@Override
		public boolean stop(Vector3d from, Vector3d to) {
			boolean hit = false;
			double x = from.x, y = from.y, z = from.z;
			AABB box = inside(x, to.y, z, x, y, z);
			if (box != null) {
				to.y = to.y < y ? box.maxY + 1.0E-4 : box.minY - 1.0E-4;
				hit = true;
			}
			y = to.y;
			box = inside(to.x, y, z, x, y, z);
			if (box != null) {
				to.x = to.x < x ? box.maxX + 1.0E-4 : box.minX - 1.0E-4;
				hit = true;
			}
			x = to.x;
			box = inside(x, y, to.z, x, y, z);
			if (box != null) {
				to.z = to.z < z ? box.maxZ + 1.0E-4 : box.minZ - 1.0E-4;
				hit = true;
			}
			return hit;
		}

		@Override
		public double depth(double x, double y, double z) {
			double top = y;
			while (top - y < Ragdoll.NO_TOP) {
				AABB box = inside(x, top == y ? y : top + 0.01, z, x, Double.MAX_VALUE, z);
				if (box == null) return top - y;
				top = box.maxY;
			}
			return Ragdoll.NO_TOP;
		}

		/** The solid box a point would be in, unless it already is: a body that starts in a wall leaves it. */
		private @Nullable AABB inside(double x, double y, double z, double fromX, double fromY, double fromZ) {
			BlockPos pos = BlockPos.containing(x, y, z);
			if (pos.equals(but) || !level.hasChunkAt(pos)) return null;
			var shape = level.getBlockState(pos).getCollisionShape(level, pos);
			if (shape.isEmpty()) return null;
			for (AABB part : shape.toAabbs()) {
				AABB box = part.move(pos);
				if (box.contains(x, y, z) && !box.contains(fromX, fromY, fromZ)) return box;
			}
			return null;
		}
	}

	private static void draw(LevelSubmitContext context) {
		if (FALLING.isEmpty()) return;
		Minecraft client = Minecraft.getInstance();
		float partial = client.getDeltaTracker().getGameTimeDeltaPartialTick(true);
		var camera = context.levelState().cameraRenderState;
		PoseStack poses = context.poseStack();
		for (Falling one : FALLING) {
			if (one.level != client.level) continue;
			Vector3d middle = one.ragdoll.middle(partial);
			double x = middle.x - camera.pos.x, y = middle.y - camera.pos.y, z = middle.z - camera.pos.z;
			if (x * x + y * y + z * z < TOO_NEAR * TOO_NEAR) continue;
			if (!camera.cullFrustum.isVisible(new AABB(middle.x - 2, middle.y - 2, middle.z - 2, middle.x + 2, middle.y + 2, middle.z + 2))) continue;

			LivingEntityRenderState state = one.state;
			state.lightCoords = net.minecraft.util.LightCoordsUtil.getLightCoords(one.level, BlockPos.containing(middle.x, middle.y + 0.2, middle.z));
			((RagdollHolder) state).pandorical$setRagdoll(new Drawn(one.ragdoll, partial));
			poses.pushPose();
			poses.translate(x, y, z);
			poses.rotate(one.ragdoll.turn(partial));
			Vector3f feet = one.ragdoll.shapeMiddle();
			poses.translate(-feet.x, -feet.y, -feet.z);
			submit(client, state, poses, context.submitNodeCollector(), camera);
			poses.popPose();
		}
	}

	@SuppressWarnings("unchecked")
	private static void submit(Minecraft client, LivingEntityRenderState state, PoseStack poses, SubmitNodeCollector to,
			net.minecraft.client.renderer.state.level.CameraRenderState camera) {
		var renderer = (EntityRenderer<?, LivingEntityRenderState>) client.getEntityRenderDispatcher().getRenderer(state);
		renderer.submit(state, poses, to, camera);
	}

	public static @Nullable Drawn drawn(Object state) {
		return state instanceof RagdollHolder holder ? holder.pandorical$getRagdoll() : null;
	}

	/** After a model is posed for a state: the pose let go of, and the limbs as they hang. */
	public static void afterPose(Model<?> model, Object state) {
		Drawn drawn = drawn(state);
		if (drawn != null) hang(model.root(), "", drawn);
		else if (state instanceof RagdollHolder holder && holder.pandorical$isLimp()) relax(model.root());
	}

	/** A dead creature lying in place of a block: fallen already, not still falling red, and holding no pose. */
	public static void atRest(LivingEntity entity, LivingEntityRenderState state) {
		boolean limp = entity instanceof Mob && lies(entity);
		((RagdollHolder) state).pandorical$setLimp(limp);
		if (!limp || !entity.isDeadOrDying()) return;
		state.deathTime = TOPPLED;
		state.hasRedOverlay = false;
	}

	/** Ticks of dying after which the game's renderer has turned a body all the way over. */
	private static final float TOPPLED = 20F;

	private static void relax(ModelPart parent) {
		for (Map.Entry<String, ModelPart> entry : ((ModelPartChildrenAccessor) (Object) parent).pandorical$children().entrySet()) {
			ModelPart part = entry.getValue();
			if (kind(entry.getKey()) == null) {
				relax(part);
				continue;
			}
			var hanging = part.getInitialPose();
			part.setRotation(hanging.xRot(), hanging.yRot(), hanging.zRot());
		}
	}

	private static void hang(ModelPart parent, String path, Drawn drawn) {
		for (Map.Entry<String, ModelPart> entry : ((ModelPartChildrenAccessor) (Object) parent).pandorical$children().entrySet()) {
			ModelPart part = entry.getValue();
			String name = path + "/" + entry.getKey();
			Ragdoll.Kind kind = kind(entry.getKey());
			if (kind == null) {
				hang(part, name, drawn);
				continue;
			}
			Ragdoll.Limb limb = drawn.ragdoll.limb(name, kind);
			float limp = drawn.ragdoll.limp(drawn.partial);
			var hanging = part.getInitialPose();
			part.xRot += (hanging.xRot() - part.xRot) * limp + limb.x(drawn.partial);
			part.yRot += (hanging.yRot() - part.yRot) * limp;
			part.zRot += (hanging.zRot() - part.zRot) * limp + limb.z(drawn.partial);
		}
	}

	private static final List<String> LIMBS = List.of("arm", "leg", "wing", "tail", "fin", "tentacle");

	/** By the names the game gives its models' parts; what is none of these moves with the trunk. */
	private static Ragdoll.@Nullable Kind kind(String part) {
		String name = part.toLowerCase(Locale.ROOT);
		if (name.equals("head")) return Ragdoll.Kind.HEAD;
		for (String limb : LIMBS) if (name.contains(limb)) return Ragdoll.Kind.LIMB;
		return null;
	}
}
