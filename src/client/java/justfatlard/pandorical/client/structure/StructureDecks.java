package justfatlard.pandorical.client.structure;

import justfatlard.pandorical.client.structure.StructureManager.ClientStructure;
import justfatlard.pandorical.client.structure.StructureManager.RelPosKey;
import justfatlard.pandorical.client.structure.StructureManager.StructurePoseSnapshot;
import justfatlard.pandorical.structure.StructureCollisions;
import justfatlard.pandorical.protocol.StandOnStructureC2S;
import justfatlard.pandorical.protocol.StandsOnStructureS2C;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

/**
 * Walkable structures: solid to the local player, and carrying them while they stand on one.
 *
 * <p>Both are measured against the structure as drawn, so the deck you see is the deck you stand
 * on. A block's model is drawn at {@code origin + R(yaw) * (rel + v)}, turning about the pose
 * origin, so a point is taken into the structure's own frame by the inverse of that, where block
 * {@code rel} fills {@code [rel, rel + 1)}.
 *
 * <p>The carry runs at the head of the player's tick, after the position it is drawn from has been
 * kept, and the structure has already ticked: the player is drawn moving by the same step the deck
 * is drawn moving, in the same frames.
 *
 * <p>Walking legs are worked out by each client from how far an entity moved in a tick, so a deck
 * under sail would have everyone on it walking on the spot. {@link #deckStep} is how far the deck
 * carried an entity this tick, taken back off before the legs are worked out.
 */
public final class StructureDecks {
	private StructureDecks() {}

	/** How far below its feet a player may find deck and be counted aboard. */
	private static final double SUPPORT_REACH = 1.2;

	/**
	 * How far the deck may be below a player already aboard. A jump's height and room to spare,
	 * so jumping on a moving deck comes down where it went up.
	 */
	private static final double AIRBORNE_REACH = 4.0;

	/**
	 * Ticks a walkable structure stays solid after it is hidden: the blocks that replace it are
	 * placed by the server in the same tick but arrive in a later packet, and without this a
	 * player standing on it drops into them.
	 */
	static final int HIDDEN_SOLID_TICKS = 10;

	/** The longest it stays solid waiting for those blocks, should they never come. */
	static final int LANDING_TICKS = 100;

	/**
	 * How far below its feet another entity may find a moving deck and have its legs measured
	 * against it: past a jump's height (1.25), so a jump on deck is not a stride at the top of it.
	 */
	private static final double ANIMATION_REACH = 1.5;

	private static ClientStructure riding;

	/** How far {@link #carry} moved the local player this tick, or null. */
	private static @org.jspecify.annotations.Nullable Vec3 carried;

	/** What {@link #sayWhere} last told the server; null before it has said anything. */
	private static @org.jspecify.annotations.Nullable StandOnStructureC2S said;

	/** A move across the deck smaller than this is the arithmetic of carrying, not a step. */
	private static final double STEP = 1.0E-3;

	/** Said again this often while aboard, in case the server had the player elsewhere and did not take it. */
	private static final int SAY_AGAIN_TICKS = 20;
	private static int sinceSaid;

	/** Tells the server where on a deck the local player stands, whenever that changes. */
	public static void sayWhere(LocalPlayer player) {
		if (!ClientPlayNetworking.canSend(StandOnStructureC2S.TYPE)) return;
		StandOnStructureC2S now = new StandOnStructureC2S("", 0, 0, 0);
		if (riding != null && !player.isPassenger()) {
			for (java.util.Map.Entry<String, ClientStructure> entry : StructureManager.byId().entrySet()) {
				if (entry.getValue() != riding) continue;
				Vec3 at = toLocal(player.position(), riding.thisTick());
				now = new StandOnStructureC2S(entry.getKey(), at.x, at.y, at.z);
				break;
			}
		}
		if (said == null && now.structureId().isEmpty()) return;
		if (said != null && said.structureId().equals(now.structureId())
				&& (now.structureId().isEmpty() || ++sinceSaid < SAY_AGAIN_TICKS)
				&& Math.abs(said.x() - now.x()) < STEP && Math.abs(said.y() - now.y()) < STEP && Math.abs(said.z() - now.z()) < STEP) return;
		said = now;
		sinceSaid = 0;
		ClientPlayNetworking.send(now);
	}

	/** Where other players stand, by entity id, as their own clients said; see {@link StandsOnStructureS2C}. */
	private static final java.util.Map<Integer, StandsOnStructureS2C> others = new java.util.concurrent.ConcurrentHashMap<>();

	public static void handleStands(StandsOnStructureS2C payload) {
		others.put(payload.entityId(), payload);
	}

	/** Where this player said they stand, or null if their client never said; an empty id is on no deck. */
	public static @org.jspecify.annotations.Nullable StandsOnStructureS2C saidStanding(net.minecraft.world.entity.Entity player) {
		return others.get(player.getId());
	}

	/** Leaving a server. */
	static void forget() {
		riding = null;
		said = null;
		others.clear();
	}

	/**
	 * How long after the local player gets up the server's word on where they stand is taken as the
	 * seat's: it comes with the news that they are up, or a tick behind it, and may come twice.
	 */
	private static final int SET_DOWN_TICKS = 5;
	private static int sinceSeated = SET_DOWN_TICKS;

	/** A seat's cushion or a step at most: how far into the deck feet may be put and be stood on it. */
	private static final double SUNK = 0.6;

	/**
	 * The server has just put the local player somewhere. Getting up off a seat on a deck under way,
	 * that is where the seat is on the deck as the server has it, which is ahead of the deck as drawn:
	 * taken as it stands, it is blocks from the seat on a fast deck, and inside a deck going down,
	 * which nobody stands on. So it is the same spot of the drawn deck they are stood on.
	 */
	public static void setDown(LocalPlayer player) {
		if (sinceSeated >= SET_DOWN_TICKS || player.isPassenger() || player.isSpectator()) return;
		ClientStructure deck = deckUnder(player.position().add(0, SUNK, 0), player.getBbWidth() / 2, ClientStructure::newest, null);
		if (deck == null || deck.newest().equals(deck.thisTick())) return;
		Vec3 spot = toWorld(toLocal(player.position(), deck.newest()), deck.thisTick());
		double half = player.getBbWidth() / 2;
		AABB feet = new AABB(spot.x - half, spot.y, spot.z - half, spot.x + half, spot.y + SUNK, spot.z + half);
		double floor = spot.y;
		for (VoxelShape shape : collisions(feet)) {
			double top = shape.max(net.minecraft.core.Direction.Axis.Y);
			if (top <= spot.y + SUNK) floor = Math.max(floor, top);
		}
		player.setPos(spot.x, floor, spot.z);
		player.setOldPosAndRot();
	}

	/** At the head of the local player's tick. */
	public static void carry(LocalPlayer player) {
		carried = null;
		sinceSeated = player.isPassenger() ? 0 : Math.min(SET_DOWN_TICKS, sinceSeated + 1);
		if (player.isPassenger() || player.isSpectator() || player.getAbilities().flying) {
			riding = null;
			return;
		}

		ClientStructure aboard = null;
		for (ClientStructure structure : StructureManager.getActive()) {
			if (!structure.walkable || !structure.visible) continue;
			double reach = structure == riding ? AIRBORNE_REACH : SUPPORT_REACH;
			if (hasDeckBeneath(structure, structure.lastTick(), player.getX(), player.getY(), player.getZ(),
					player.getBbWidth() / 2, reach)) {
				aboard = structure;
				break;
			}
		}
		riding = aboard;
		if (aboard != null) {
			double x = player.getX(), y = player.getY(), z = player.getZ();
			move(player, aboard.lastTick(), aboard.thisTick());
			if (player.getX() != x || player.getY() != y || player.getZ() != z) {
				carried = new Vec3(player.getX() - x, player.getY() - y, player.getZ() - z);
			}
		}
	}

	/**
	 * How far a moving deck carried this entity this tick, for its walk animation, or null if none
	 * did. The local player's is the step {@link #carry} took. Anyone else, another player or a mob,
	 * is drawn on the deck and carried with it between updates
	 * ({@code DeckRiderInterpolationHandler}), so theirs is how far the deck under where they stood
	 * at the start of the tick moved over it.
	 */
	public static @org.jspecify.annotations.Nullable Vec3 deckStep(net.minecraft.world.entity.LivingEntity entity) {
		if (entity instanceof LocalPlayer) return carried;
		if (!StructureManager.anyDeckMoving()) return null;
		double x = entity.xo, y = entity.yo, z = entity.zo;
		for (ClientStructure structure : StructureManager.getActive()) {
			if (!structure.walkable || !structure.visible) continue;
			StructurePoseSnapshot from = structure.lastTick();
			StructurePoseSnapshot to = structure.thisTick();
			if (from.equals(to)) continue;
			if (hasDeckBeneath(structure, from, x, y, z, entity.getBbWidth() / 2, ANIMATION_REACH)) {
				Vec3 there = carriedTo(x, y, z, from, to);
				return new Vec3(there.x - x, there.y - y, there.z - z);
			}
		}
		return null;
	}

	/**
	 * The walkable deck under this point, each structure at the pose given, or null. The deck
	 * already being stood on is held to the looser reach, so a jump on it stays on it.
	 */
	public static @org.jspecify.annotations.Nullable ClientStructure deckUnder(Vec3 at, double halfWidth,
			java.util.function.Function<ClientStructure, StructurePoseSnapshot> pose,
			@org.jspecify.annotations.Nullable ClientStructure current) {
		for (ClientStructure structure : StructureManager.getActive()) {
			if (!structure.walkable || !structure.visible) continue;
			double reach = structure == current ? AIRBORNE_REACH : SUPPORT_REACH;
			if (hasDeckBeneath(structure, pose.apply(structure), at.x, at.y, at.z, halfWidth, reach)) {
				return structure;
			}
		}
		return null;
	}

	/** A point in the structure's own unturned frame, measured from its pose origin. */
	public static Vec3 toLocal(Vec3 at, StructurePoseSnapshot pose) {
		double yaw = Math.toRadians(pose.yaw());
		double dx = at.x - pose.x();
		double dz = at.z - pose.z();
		return new Vec3(dx * Math.cos(yaw) + dz * Math.sin(yaw), at.y - pose.y(),
			-dx * Math.sin(yaw) + dz * Math.cos(yaw));
	}

	/** The inverse of {@link #toLocal}. */
	public static Vec3 toWorld(Vec3 local, StructurePoseSnapshot pose) {
		double yaw = Math.toRadians(pose.yaw());
		return new Vec3(pose.x() + local.x * Math.cos(yaw) - local.z * Math.sin(yaw), pose.y() + local.y,
			pose.z() + local.x * Math.sin(yaw) + local.z * Math.cos(yaw));
	}

	/**
	 * A walkable structure is being hidden, which is a ship docking: it is replaced where it now
	 * is by real blocks, at the newest pose rather than the one still being blended toward.
	 */
	static void hidden(ClientStructure structure) {
		if (!structure.walkable) return;
		LocalPlayer player = net.minecraft.client.Minecraft.getInstance().player;
		StructurePoseSnapshot drawn = structure.thisTick();
		structure.settle();
		structure.solidTicks = HIDDEN_SOLID_TICKS;
		structure.landingTicks = LANDING_TICKS;
		if (player != null && structure == riding) {
			move(player, drawn, structure.thisTick());
		}
		if (structure == riding) {
			riding = null;
			// The server takes the player off a deck it hides, so the next one is said afresh.
			said = null;
		}
	}

	/** How many of a hidden structure's blocks are looked for in the world before it is taken as not there yet. */
	private static final int LANDING_SAMPLE = 16;

	/** Whether the blocks that replace a hidden structure have arrived where it stands. */
	static boolean landed(ClientStructure structure) {
		var level = net.minecraft.client.Minecraft.getInstance().level;
		if (level == null) return true;
		int looked = 0;
		for (java.util.Map.Entry<RelPosKey, BlockState> block : structure.blocks.entrySet()) {
			if (block.getValue().isAir()) continue;
			RelPosKey rel = block.getKey();
			Vec3 centre = toWorld(new Vec3(rel.x() + 0.5, rel.y() + 0.5, rel.z() + 0.5), structure.thisTick());
			if (level.getBlockState(BlockPos.containing(centre)).is(block.getValue().getBlock())) return true;
			if (++looked >= LANDING_SAMPLE) break;
		}
		return false;
	}

	/** Everything solid a walkable structure puts inside {@code area}, for the local player. */
	public static List<VoxelShape> collisions(AABB area) {
		List<VoxelShape> shapes = null;
		for (ClientStructure structure : StructureManager.getActive()) {
			if (!structure.walkable || !(structure.visible || structure.solidTicks > 0)) continue;
			shapes = addCollisions(structure, structure.thisTick(), area, shapes);
		}
		return shapes == null ? List.of() : shapes;
	}

	private static List<VoxelShape> addCollisions(ClientStructure structure, StructurePoseSnapshot pose,
												   AABB area, List<VoxelShape> into) {
		return StructureCollisions.add(new StructureCollisions.Cells() {
			@Override
			public BlockState at(int x, int y, int z) {
				return structure.blocks.get(new RelPosKey(x, y, z));
			}

			@Override
			public boolean mayHold(int x0, int y0, int z0, int x1, int y1, int z1) {
				return structure.mayHold(x0, y0, z0, x1, y1, z1);
			}
		}, pose.x(), pose.y(), pose.z(), pose.yaw(), area, into);
	}

	/**
	 * Whether a walkable structure has a ladder, vine or anything else climbable at this entity's
	 * feet: on a ship at sea there is no block in the world to climb, only the one drawn.
	 */
	public static boolean climbable(net.minecraft.world.entity.LivingEntity entity) {
		for (ClientStructure structure : StructureManager.getActive()) {
			if (!structure.walkable || !structure.visible) continue;
			StructurePoseSnapshot pose = structure.thisTick();
			double yaw = Math.toRadians(pose.yaw());
			double dx = entity.getX() - pose.x();
			double dz = entity.getZ() - pose.z();
			int x = Mth.floor(dx * Math.cos(yaw) + dz * Math.sin(yaw));
			int z = Mth.floor(-dx * Math.sin(yaw) + dz * Math.cos(yaw));
			int y = Mth.floor(entity.getY() - pose.y());
			if (!structure.mayHold(x, y, z, x, y, z)) continue;
			BlockState state = structure.blocks.get(new RelPosKey(x, y, z));
			if (state != null && (state.is(net.minecraft.tags.BlockTags.CLIMBABLE)
					|| justfatlard.pandorical.client.content.ContentManager.isClimbable(state))) {
				return true;
			}
		}
		return false;
	}

	/** Blocks a mod answers a use of on a walkable structure; see {@code StructureApi.onBlockUse}. */
	public static final net.minecraft.tags.TagKey<net.minecraft.world.level.block.Block> USABLE = net.minecraft.tags.TagKey.create(
		net.minecraft.core.registries.Registries.BLOCK, net.minecraft.resources.Identifier.fromNamespaceAndPath("pandorical", "usable_on_structures"));

	/** A block of a structure the player is pointing at: which structure, and where in it. */
	public record Pick(String structureId, int x, int y, int z) {}

	/**
	 * What pressing use now means on a walkable structure, if anything: the nearest block along the
	 * player's look on any of them, if it is one tagged usable and nothing in the world stands nearer.
	 *
	 * <p>Against each structure where it stands this tick, then where it stood last tick: a key is
	 * handled after the tick's packets have moved a structure but before the player standing on it is
	 * carried along, so on a ship under way the player's eye is a tick behind the ship, and a click at
	 * a door's thin board would miss it by a tick's sailing. The server holds a use to the structure's
	 * last few poses, so it takes either.
	 */
	public static @org.jspecify.annotations.Nullable Pick usePick(LocalPlayer player, net.minecraft.world.phys.HitResult worldHit) {
		Pick now = usePick(player, worldHit, false);
		return now != null ? now : usePick(player, worldHit, true);
	}

	private static @org.jspecify.annotations.Nullable Pick usePick(LocalPlayer player, net.minecraft.world.phys.HitResult worldHit, boolean lastTick) {
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getViewVector(1);
		double reach = player.blockInteractionRange();
		if (worldHit != null && worldHit.getType() != net.minecraft.world.phys.HitResult.Type.MISS) {
			reach = Math.min(reach, eye.distanceTo(worldHit.getLocation()) + 1.0E-3);
		}
		Pick nearest = null;
		BlockState nearestState = null;
		double best = reach;
		for (java.util.Map.Entry<String, ClientStructure> entry : StructureManager.byId().entrySet()) {
			ClientStructure structure = entry.getValue();
			if (!structure.walkable || !structure.visible) continue;
			StructurePoseSnapshot pose = lastTick ? structure.lastTick() : structure.thisTick();
			double[] hit = justfatlard.pandorical.structure.StructureRay.nearest(eye.x - pose.x(), eye.y - pose.y(), eye.z - pose.z(),
				look.x, look.y, look.z, pose.yaw(), best, (x, y, z) -> structure.blocks.get(new RelPosKey(x, y, z)));
			if (hit != null && hit[0] < best) {
				best = hit[0];
				nearest = new Pick(entry.getKey(), (int) hit[1], (int) hit[2], (int) hit[3]);
				nearestState = structure.blocks.get(new RelPosKey(nearest.x(), nearest.y(), nearest.z()));
			}
		}
		// The tag alone, the same test the server's handlers make: a block the client took over the
		// click for and the server then passed on would be a click that did nothing.
		return nearestState != null && nearestState.is(USABLE) ? nearest : null;
	}

	/** Deck within {@code reach} below any corner of feet at this point, {@code halfWidth} across. */
	private static boolean hasDeckBeneath(ClientStructure structure, StructurePoseSnapshot pose,
										  double px, double py, double pz, double halfWidth, double reach) {
		double yaw = Math.toRadians(pose.yaw());
		double cos = Math.cos(yaw);
		double sin = Math.sin(yaw);
		double half = halfWidth - 1.0E-3;
		double ly = py - pose.y();
		int top = Mth.floor(ly - 0.05);
		int bottom = Mth.floor(ly - reach);

		// Nowhere near it: one bounds test rather than a lookup per corner and layer.
		double cx = px - pose.x();
		double cz = pz - pose.z();
		int lx = Mth.floor(cx * cos + cz * sin);
		int lz = Mth.floor(-cx * sin + cz * cos);
		int spread = Mth.ceil(half) + 1;
		if (!structure.mayHold(lx - spread, bottom, lz - spread, lx + spread, top, lz + spread)) return false;

		for (int corner = 0; corner < 4; corner++) {
			double dx = px + ((corner & 1) == 0 ? -half : half) - pose.x();
			double dz = pz + ((corner & 2) == 0 ? -half : half) - pose.z();
			int x = Mth.floor(dx * cos + dz * sin);
			int z = Mth.floor(-dx * sin + dz * cos);
			for (int y = top; y >= bottom; y--) {
				BlockState state = structure.blocks.get(new RelPosKey(x, y, z));
				if (state != null && !state.isAir()
						&& !state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty()) {
					return true;
				}
			}
		}
		return false;
	}

	/** Where a point on the deck at one pose is at another. */
	private static Vec3 carriedTo(double x, double y, double z, StructurePoseSnapshot from, StructurePoseSnapshot to) {
		double fromYaw = Math.toRadians(from.yaw());
		double dx = x - from.x();
		double dz = z - from.z();
		double lx = dx * Math.cos(fromYaw) + dz * Math.sin(fromYaw);
		double lz = -dx * Math.sin(fromYaw) + dz * Math.cos(fromYaw);

		double toYaw = Math.toRadians(to.yaw());
		return new Vec3(
			to.x() + lx * Math.cos(toYaw) - lz * Math.sin(toYaw),
			y + (to.y() - from.y()),
			to.z() + lx * Math.sin(toYaw) + lz * Math.cos(toYaw));
	}

	/** Move the player from where they stand on the deck at one pose to the same spot at another. */
	private static void move(LocalPlayer player, StructurePoseSnapshot from, StructurePoseSnapshot to) {
		if (from.equals(to)) return;

		player.setPos(carriedTo(player.getX(), player.getY(), player.getZ(), from, to));

		float turn = Mth.wrapDegrees(to.yaw() - from.yaw());
		if (turn != 0) {
			// The deck turns them and their momentum with it.
			player.setYRot(player.getYRot() + turn);
			double t = Math.toRadians(turn);
			Vec3 v = player.getDeltaMovement();
			player.setDeltaMovement(v.x * Math.cos(t) - v.z * Math.sin(t), v.y,
				v.x * Math.sin(t) + v.z * Math.cos(t));
		}
	}
}
