package justfatlard.pandorical.structure;

import justfatlard.pandorical.api.BlockEntry;
import justfatlard.pandorical.api.Capabilities;
import justfatlard.pandorical.api.CellsDrawing;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.RelPos;
import justfatlard.pandorical.api.StructureApi;
import justfatlard.pandorical.api.StructureDrawings;
import justfatlard.pandorical.api.StructurePose;
import justfatlard.pandorical.protocol.DespawnStructureS2C;
import justfatlard.pandorical.protocol.SetStructureDrawingsS2C;
import justfatlard.pandorical.protocol.SetStructureDrawingsV2S2C;
import justfatlard.pandorical.protocol.SetStructureDryS2C;
import justfatlard.pandorical.protocol.SetStructureSignsS2C;
import justfatlard.pandorical.protocol.SetStructureTextureSpanS2C;
import justfatlard.pandorical.protocol.SetStructureVisibleS2C;
import justfatlard.pandorical.protocol.SetStructureWalkableS2C;
import justfatlard.pandorical.protocol.SpawnStructureS2C;
import justfatlard.pandorical.protocol.StandsOnStructureS2C;
import justfatlard.pandorical.protocol.StructureBlockEntry;
import justfatlard.pandorical.protocol.StructureRelPos;
import justfatlard.pandorical.protocol.UpdateStructureBlocksS2C;
import justfatlard.pandorical.protocol.UpdateStructurePoseS2C;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public final class StructureRegistry implements StructureApi {
	public static final StructureRegistry INSTANCE = new StructureRegistry();

	private static final class StructureState implements StructureCollisions.Cells {
		final Entity anchorEntity;
		final Map<RelPos, BlockState> blocks;
		/** The blocks drawn as a build in their place; see {@link StructureRegistry#drawings()}. */
		final Map<RelPos, CellsDrawing> drawings = new java.util.HashMap<>();
		/** The words on its signs, as the game saves them. */
		final Map<RelPos, CompoundTag> signs = new java.util.HashMap<>();
		StructurePose pose;
		/** The poses it has held lately, newest last: what a client may still be drawing. */
		final java.util.ArrayDeque<StructurePose> recent = new java.util.ArrayDeque<>();
		final java.util.ArrayDeque<StructurePose> trail = new java.util.ArrayDeque<>();
		boolean visible;
		boolean walkable;
		DryCells dry = new DryCells(List.of());
		float scale = 1.0F;
		int textureSpan = 1;
		/** How far from the pose's origin, across, and how low and high, any block reaches; see {@link #bound}. */
		double reachSq;
		int minY;
		int maxY;
		int minX, maxX, minZ, maxZ;

		StructureState(Entity anchorEntity, Map<RelPos, BlockState> blocks, StructurePose pose, boolean visible) {
			this.anchorEntity = anchorEntity;
			this.blocks = blocks;
			this.pose = pose;
			this.recent.add(pose);
			this.trail.add(pose);
			this.visible = visible;
			bound();
		}

		/** Asked again whenever the blocks change: climbing skips a structure nobody stands within. */
		void bound() {
			double far = 0;
			int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
			minX = minZ = Integer.MAX_VALUE;
			maxX = maxZ = Integer.MIN_VALUE;
			for (RelPos pos : blocks.keySet()) {
				double x = Math.max(Math.abs(pos.x()), Math.abs(pos.x() + 1));
				double z = Math.max(Math.abs(pos.z()), Math.abs(pos.z() + 1));
				far = Math.max(far, x * x + z * z);
				low = Math.min(low, pos.y());
				high = Math.max(high, pos.y());
				minX = Math.min(minX, pos.x()); maxX = Math.max(maxX, pos.x());
				minZ = Math.min(minZ, pos.z()); maxZ = Math.max(maxZ, pos.z());
			}
			reachSq = far;
			minY = low;
			maxY = high;
		}

		@Override
		public BlockState at(int x, int y, int z) {
			return blocks.get(new RelPos(x, y, z));
		}

		@Override
		public boolean mayHold(int x0, int y0, int z0, int x1, int y1, int z1) {
			return x1 >= minX && x0 <= maxX && y1 >= minY && y0 <= maxY && z1 >= minZ && z0 <= maxZ;
		}

		void moveTo(StructurePose next) {
			pose = next;
			recent.addLast(next);
			while (recent.size() > RECENT_POSES) recent.removeFirst();
			trail.addLast(next);
			while (trail.size() > TRAIL_POSES) trail.removeFirst();
		}
	}

	/**
	 * How many of a structure's last poses a player's click or climb is held to: about half a second
	 * of ticks, enough to cover the client's smoothing and an ordinary round trip.
	 */
	private static final int RECENT_POSES = 10;
	/**
	 * How far back a player's word that they stand on it is held to: two seconds. On a slow
	 * connection they are on the deck of a second ago, and docking puts a player it does not believe
	 * is aboard over the side.
	 */
	private static final int TRAIL_POSES = 40;

	private final Map<String, StructureState> structures = new ConcurrentHashMap<>();
	/**
	 * The few that can be stood on or keep the sea out, and what hangs on each entity: asked for every
	 * living thing every tick and every entity a player comes near, where a town may hold hundreds of
	 * structures that are only to look at.
	 */
	private final Map<String, StructureState> walkable = new ConcurrentHashMap<>();
	private final Map<String, StructureState> dry = new ConcurrentHashMap<>();
	private final Map<Entity, Set<String>> byAnchor = new ConcurrentHashMap<>();

	private void put(String structureId, StructureState state) {
		StructureState replaced = structures.put(structureId, state);
		if (replaced != null) unlist(structureId, replaced);
		byAnchor.computeIfAbsent(state.anchorEntity, anchor -> ConcurrentHashMap.newKeySet()).add(structureId);
	}

	/** Out of every list but {@link #structures}, which the caller takes it from. */
	private void unlist(String structureId, StructureState state) {
		walkable.remove(structureId, state);
		dry.remove(structureId, state);
		byAnchor.computeIfPresent(state.anchorEntity, (anchor, ids) -> {
			ids.remove(structureId);
			return ids.isEmpty() ? null : ids;
		});
	}

	private static void list(Map<String, StructureState> in, String structureId, StructureState state, boolean listed) {
		if (listed) in.put(structureId, state);
		else in.remove(structureId);
	}

	private StructureRegistry() {}

	private final java.util.List<justfatlard.pandorical.api.StructureUseHandler> useHandlers =
		new java.util.concurrent.CopyOnWriteArrayList<>();

	@Override
	public void onBlockUse(justfatlard.pandorical.api.StructureUseHandler handler) {
		useHandlers.add(handler);
	}

	/**
	 * A player pressed use on a block of a structure, as their client drew it: to the handlers, if
	 * the block is there and was within their reach where the structure stood at any moment lately.
	 * Held to reach the way vanilla holds a click on a block in the world, with the same margin.
	 */
	public void use(net.minecraft.server.level.ServerPlayer player, String structureId, RelPos pos) {
		if (player.isSpectator() || !player.isAlive()) return;
		StructureState state = structures.get(structureId);
		if (state == null || !state.walkable || !state.visible || state.anchorEntity.level() != player.level()) return;
		BlockState block = state.blocks.get(pos);
		if (block == null || block.isAir()) return;

		double reach = player.blockInteractionRange() + 1.0 + 0.87;
		net.minecraft.world.phys.Vec3 eye = player.getEyePosition();
		boolean near = false;
		for (StructurePose pose : state.recent) {
			if (eye.distanceToSqr(worldPoint(pose, pos.x() + 0.5, pos.y() + 0.5, pos.z() + 0.5)) <= reach * reach) {
				near = true;
				break;
			}
		}
		if (!near) return;

		for (justfatlard.pandorical.api.StructureUseHandler handler : useHandlers) {
			net.minecraft.world.InteractionResult result = handler.use(player, state.anchorEntity, structureId, pos, block);
			if (result != net.minecraft.world.InteractionResult.PASS) return;
		}
	}

	/** Where a player's own client has them standing; a null structure is on none. */
	private record Stander(@org.jspecify.annotations.Nullable String structureId, net.minecraft.world.phys.Vec3 at) {
		private static final Stander ASHORE = new Stander(null, net.minecraft.world.phys.Vec3.ZERO);
	}

	/** By player; one whose client never said is not here. */
	private final Map<java.util.UUID, Stander> standers = new ConcurrentHashMap<>();
	/** Players whose standing is still to be sent on; see {@link #flushStanders}. */
	private final Set<java.util.UUID> movedStanders = ConcurrentHashMap.newKeySet();

	/**
	 * How far the spot a client says it stands on may be from where the server has the player, at
	 * the nearest of the structure's recent poses: a fast deck's travel over a slow round trip.
	 */
	private static final double STANDING_SLACK = 6;

	/** A player's client said where on a structure it stands: {@code at} in the structure's frame, or an empty id for none. */
	public void stand(ServerPlayer player, String structureId, net.minecraft.world.phys.Vec3 at) {
		StructureState state = structures.get(structureId);
		Stander stander = state != null && standsNear(player, state, at) ? new Stander(structureId, at) : Stander.ASHORE;
		if (!stander.equals(standers.put(player.getUUID(), stander))) movedStanders.add(player.getUUID());
	}

	private static boolean standsNear(ServerPlayer player, StructureState state, net.minecraft.world.phys.Vec3 at) {
		if (!state.walkable || !state.visible || player.isPassenger() || state.anchorEntity.level() != player.level()) return false;
		for (StructurePose pose : state.trail) {
			if (worldPoint(pose, at.x, at.y, at.z).distanceToSqr(player.position()) <= STANDING_SLACK * STANDING_SLACK) return true;
		}
		return false;
	}

	/** Where on this structure the player's own client has them standing, in its frame, or null. */
	public net.minecraft.world.phys.@org.jspecify.annotations.Nullable Vec3 standingOn(ServerPlayer player, String structureId) {
		Stander stander = standers.get(player.getUUID());
		return stander != null && structureId.equals(stander.structureId()) ? stander.at() : null;
	}

	/** @hidden */
	public void forgetStander(ServerPlayer player) {
		standers.remove(player.getUUID());
		movedStanders.remove(player.getUUID());
	}

	/** Ahead of the tracker pass that sends positions, so each player's spot arrives before the position it explains. */
	private void flushStanders(ServerLevel level) {
		if (movedStanders.isEmpty()) return;
		for (ServerPlayer player : level.players()) {
			if (!movedStanders.remove(player.getUUID())) continue;
			for (ServerPlayer watcher : PlayerLookup.tracking(player)) sendStander(player, watcher);
		}
	}

	private void sendStander(ServerPlayer player, ServerPlayer watcher) {
		Stander stander = standers.get(player.getUUID());
		if (stander == null || !ServerPlayNetworking.canSend(watcher, StandsOnStructureS2C.TYPE)) return;
		ServerPlayNetworking.send(watcher, new StandsOnStructureS2C(player.getId(),
			stander.structureId() == null ? "" : stander.structureId(), stander.at().x, stander.at().y, stander.at().z));
	}

	/**
	 * A walkable structure was hidden, which is a ship docking: everyone standing on it is set
	 * down on the same spot where it now is. Their client has moved them there too, but as an
	 * ordinary step it is refused when the structure turned far or its blocks stand in the way,
	 * and a refusal puts them back where the deck no longer is. A teleport settles it: the server
	 * takes no step from before it. Their look and momentum stay their client's.
	 */
	private void setDownStanders(String structureId, StructureState state) {
		if (!(state.anchorEntity.level() instanceof ServerLevel level)) return;
		for (ServerPlayer player : List.copyOf(level.players())) {
			net.minecraft.world.phys.Vec3 at = standingOn(player, structureId);
			if (at == null || player.isPassenger() || player.isSpectator() || !player.isAlive()) continue;
			net.minecraft.world.phys.Vec3 spot = worldPoint(state.pose, at.x, at.y, at.z);
			player.teleportTo(spot.x, spot.y, spot.z);
			player.resetFallDistance();
			standers.put(player.getUUID(), Stander.ASHORE);
			movedStanders.add(player.getUUID());
		}
	}

	/** A point in a structure's own frame, in the world, with the structure at this pose. */
	private static net.minecraft.world.phys.Vec3 worldPoint(StructurePose pose, double lx, double ly, double lz) {
		double yaw = Math.toRadians(pose.yaw());
		double cos = Math.cos(yaw);
		double sin = Math.sin(yaw);
		return new net.minecraft.world.phys.Vec3(pose.x() + lx * cos - lz * sin, pose.y() + ly, pose.z() + lx * sin + lz * cos);
	}

	/**
	 * The climbable block a walkable structure has at this entity's feet, if any: a ladder or vine
	 * on a ship at sea is not a block in the world, so the game's own climbing check finds air there.
	 * Answered the way the client finds the deck under a player, turning the point into the
	 * structure's own frame - against each of its recent poses, since a player climbs the ladder
	 * their client draws, which on a moving ship is a little behind where the server has it.
	 */
	public boolean climbableAt(Entity entity) {
		if (walkable.isEmpty()) return false;
		for (StructureState state : walkable.values()) {
			if (!state.walkable || !state.visible || state.anchorEntity.isRemoved() || state.anchorEntity.level() != entity.level()) continue;
			for (StructurePose pose : state.recent) {
				double dx = entity.getX() - pose.x();
				double dz = entity.getZ() - pose.z();
				double ly = entity.getY() - pose.y();
				if (ly < state.minY || ly >= state.maxY + 1 || dx * dx + dz * dz > state.reachSq) continue;
				double yaw = Math.toRadians(pose.yaw());
				int x = net.minecraft.util.Mth.floor(dx * Math.cos(yaw) + dz * Math.sin(yaw));
				int z = net.minecraft.util.Mth.floor(-dx * Math.sin(yaw) + dz * Math.cos(yaw));
				int y = net.minecraft.util.Mth.floor(entity.getY() - pose.y());
				BlockState block = state.blocks.get(new RelPos(x, y, z));
				if (block != null && block.is(net.minecraft.tags.BlockTags.CLIMBABLE)) return true;
			}
		}
		return false;
	}

	/**
	 * What walkable structures put inside {@code area} in this level, for something the server
	 * moves: a mob, an item, a falling block, or nothing in particular when it asks whether there is
	 * room. Players are left out. One whose client walks structures stands on the deck it draws,
	 * which on a moving structure is a little behind this one, and a step judged against this deck
	 * as well is sent back; one whose client does not cannot stand on a moving deck it is never
	 * shown, and holding them up here would only fight the fall their client sees.
	 */
	public List<net.minecraft.world.phys.shapes.VoxelShape> collisions(net.minecraft.world.level.Level level,
			@org.jspecify.annotations.Nullable Entity source, net.minecraft.world.phys.AABB area) {
		if (walkable.isEmpty() || source instanceof net.minecraft.world.entity.player.Player) return List.of();
		List<net.minecraft.world.phys.shapes.VoxelShape> shapes = null;
		for (StructureState state : walkable.values()) {
			if (!state.walkable || !state.visible || state.scale != 1.0F) continue;
			Entity anchor = state.anchorEntity;
			if (anchor.isRemoved() || anchor.level() != level) continue;
			if (source != null && (source == anchor || source.getRootVehicle() == anchor)) continue;
			StructurePose pose = state.pose;
			shapes = StructureCollisions.add(state, pose.x(), pose.y(), pose.z(), pose.yaw(), area, shapes);
		}
		return shapes == null ? List.of() : shapes;
	}

	/**
	 * {@link #dryAt(Entity, double, double, double)} at the point of this block nearest the entity's
	 * middle, as {@link DryCells#pointFor} picks it: asked for every wet block around every entity.
	 */
	public boolean dryAt(Entity entity, net.minecraft.core.BlockPos pos) {
		if (dry.isEmpty()) return false;
		net.minecraft.world.phys.AABB box = entity.getBoundingBox();
		return dryAt(entity,
			Math.clamp((box.minX + box.maxX) * 0.5, pos.getX() + 1.0E-3, pos.getX() + 1 - 1.0E-3),
			Math.clamp((box.minY + box.maxY) * 0.5, pos.getY() + 1.0E-3, pos.getY() + 1 - 1.0E-3),
			Math.clamp((box.minZ + box.maxZ) * 0.5, pos.getZ() + 1.0E-3, pos.getZ() + 1 - 1.0E-3));
	}

	/**
	 * Whether this point is in a dry cell of a structure in the entity's level, at any pose it has
	 * held lately: a player is in the hold their client draws, a little behind the server's.
	 */
	public boolean dryAt(Entity entity, double x, double y, double z) {
		for (StructureState state : dry.values()) {
			if (state.dry.isEmpty() || !state.visible || state.anchorEntity.isRemoved() || state.anchorEntity.level() != entity.level()) continue;
			for (StructurePose pose : state.recent) {
				if (state.dry.holds(pose.x(), pose.y(), pose.z(), pose.yaw(), x, y, z)) return true;
			}
		}
		return false;
	}

	@Override
	public void spawn(Entity anchorEntity, String structureId, List<BlockEntry> blocks, StructurePose initialPose) {
		Map<RelPos, BlockState> blockMap = new LinkedHashMap<>();
		for (BlockEntry entry : blocks) blockMap.put(entry.pos(), entry.state());

		StructureState state = new StructureState(anchorEntity, blockMap, initialPose, true);
		for (BlockEntry entry : blocks) {
			if (entry.drawing() != null) state.drawings.put(entry.pos(), entry.drawing());
			else state.drawings.remove(entry.pos());
			if (entry.signWords() != null) state.signs.put(entry.pos(), entry.signWords());
			else state.signs.remove(entry.pos());
		}
		put(structureId, state);

		SpawnStructureS2C packet = buildSpawnPacket(structureId, state);
		broadcastToTrackers(state.anchorEntity, packet);
		sendDrawings(state.anchorEntity, structureId, state.drawings);
		sendSigns(state.anchorEntity, structureId, state.signs);
	}

	private final Drawings drawings = new Drawings();

	@Override
	public StructureDrawings drawings() {
		return drawings;
	}

	/** The providers, asked in the order they came. */
	private static final class Drawings implements StructureDrawings {
		private final List<StructureDrawings.Provider> providers = new java.util.concurrent.CopyOnWriteArrayList<>();
		private final Set<StructureDrawings.Provider> failed = ConcurrentHashMap.newKeySet();

		@Override
		public void register(StructureDrawings.Provider provider) {
			providers.add(java.util.Objects.requireNonNull(provider, "provider"));
		}

		@Override
		public java.util.Optional<CellsDrawing> find(BlockState state, net.minecraft.nbt.@org.jspecify.annotations.Nullable CompoundTag blockEntityData) {
			for (StructureDrawings.Provider provider : providers) {
				java.util.Optional<CellsDrawing> found;
				try {
					found = provider.draw(state, blockEntityData);
				} catch (RuntimeException e) {
					if (failed.add(provider)) justfatlard.pandorical.Pandorical.LOGGER.error("A structure drawing provider failed on {}; it is skipped wherever it fails", state, e);
					continue;
				}
				if (found != null && found.isPresent()) return found;
			}
			return java.util.Optional.empty();
		}
	}

	/** About a quarter of what one payload may carry: drawings past it go in another. */
	private static final int DRAWINGS_PER_PAYLOAD = 256 * 1024;

	/** These drawings to every tracker that draws them, split so no one payload is too large to send. */
	private void sendDrawings(Entity anchorEntity, String structureId, Map<RelPos, CellsDrawing> drawn) {
		if (drawn.isEmpty()) return;
		DrawingPackets packets = new DrawingPackets(structureId, drawn);
		for (ServerPlayer player : PlayerLookup.tracking(anchorEntity)) {
			if (PandoricalApi.hasCapability(player, Capabilities.STRUCTURES) && PandoricalApi.hasCapability(player, Capabilities.STRUCTURE_CELLS)) packets.send(player);
		}
	}

	private void sendSigns(Entity anchorEntity, String structureId, Map<RelPos, CompoundTag> written) {
		if (written.isEmpty()) return;
		List<SetStructureSignsS2C> packets = signPackets(structureId, written);
		for (ServerPlayer player : PlayerLookup.tracking(anchorEntity)) {
			if (PandoricalApi.hasCapability(player, Capabilities.STRUCTURES)) sendSigns(player, packets);
		}
	}

	/** A client from before signs were sent has no such channel, and draws them blank. */
	private static void sendSigns(ServerPlayer player, List<SetStructureSignsS2C> packets) {
		if (!ServerPlayNetworking.canSend(player, SetStructureSignsS2C.TYPE)) return;
		for (SetStructureSignsS2C packet : packets) ServerPlayNetworking.send(player, packet);
	}

	private static List<SetStructureSignsS2C> signPackets(String structureId, Map<RelPos, CompoundTag> written) {
		return batches(written, CompoundTag::sizeInBytes,
			(pos, words) -> new SetStructureSignsS2C.Entry(pos.x(), pos.y(), pos.z(), words),
			batch -> new SetStructureSignsS2C(structureId, batch));
	}

	/**
	 * A batch of drawings as each channel carries it, made once for however many players it goes
	 * to: with their texture spans to a client that reads {@link SetStructureDrawingsV2S2C}, and on
	 * the old channel, without, to one that has only that.
	 */
	private static final class DrawingPackets {
		private final String structureId;
		private final Map<RelPos, CellsDrawing> drawn;
		private List<SetStructureDrawingsV2S2C> spanned;
		private List<SetStructureDrawingsS2C> plain;

		DrawingPackets(String structureId, Map<RelPos, CellsDrawing> drawn) {
			this.structureId = structureId;
			this.drawn = drawn;
		}

		void send(ServerPlayer player) {
			if (ServerPlayNetworking.canSend(player, SetStructureDrawingsV2S2C.TYPE)) {
				if (spanned == null) spanned = batches(drawn, CellsDrawing::weight, (pos, drawing) -> SetStructureDrawingsV2S2C.Entry.of(pos.x(), pos.y(), pos.z(), drawing),
					batch -> new SetStructureDrawingsV2S2C(structureId, batch));
				for (SetStructureDrawingsV2S2C packet : spanned) ServerPlayNetworking.send(player, packet);
			} else {
				if (plain == null) plain = batches(drawn, CellsDrawing::weight, (pos, drawing) -> SetStructureDrawingsS2C.Entry.of(pos.x(), pos.y(), pos.z(), drawing),
					batch -> new SetStructureDrawingsS2C(structureId, batch));
				for (SetStructureDrawingsS2C packet : plain) ServerPlayNetworking.send(player, packet);
			}
		}
	}

	/** These as entries, split into payloads so no one is too large to send. */
	private static <V, E, P> List<P> batches(Map<RelPos, V> drawn, java.util.function.ToIntFunction<V> weigh, java.util.function.BiFunction<RelPos, V, E> entry,
			java.util.function.Function<List<E>, P> payload) {
		List<P> out = new java.util.ArrayList<>();
		List<E> batch = new java.util.ArrayList<>();
		int weight = 0;
		for (Map.Entry<RelPos, V> drawing : drawn.entrySet()) {
			int next = weigh.applyAsInt(drawing.getValue());
			if (!batch.isEmpty() && weight + next > DRAWINGS_PER_PAYLOAD) {
				out.add(payload.apply(batch));
				batch = new java.util.ArrayList<>();
				weight = 0;
			}
			batch.add(entry.apply(drawing.getKey(), drawing.getValue()));
			weight += next;
		}
		if (!batch.isEmpty()) out.add(payload.apply(batch));
		return out;
	}

	/** @hidden */
	public void clear() {
		structures.clear();
		pendingPoses.clear();
		standers.clear();
		movedStanders.clear();
		walkable.clear();
		dry.clear();
		byAnchor.clear();
	}

	/** Poses held for the tracker pass; see {@link #flushPoses}. */
	private final Set<String> pendingPoses = ConcurrentHashMap.newKeySet();

	@Override
	public void updatePose(String structureId, StructurePose pose) {
		StructureState state = structures.get(structureId);
		if (state == null) return;
		boolean moved = !pose.equals(state.pose);
		state.moveTo(pose);
		if (moved) pendingPoses.add(structureId);
	}

	/**
	 * Called at the head of {@code ChunkMap.tick()}, the pass that sends tracked entity positions,
	 * so a structure's pose and the entities riding it land in the same client tick. A pose sent
	 * mid-tick runs a tick ahead of its riders.
	 */
	public void flushPoses(ServerLevel level) {
		forgetUnloaded(level);
		flushStanders(level);
		if (pendingPoses.isEmpty()) return;
		for (Iterator<String> it = pendingPoses.iterator(); it.hasNext();) {
			String structureId = it.next();
			StructureState state = structures.get(structureId);
			if (state == null) {
				it.remove();
				continue;
			}
			if (state.anchorEntity.level() != level) continue;
			it.remove();
			sendPose(structureId, state);
		}
	}

	/**
	 * A structure whose anchor has left the world - unloaded with its chunk, gone to another
	 * dimension, killed - is gone from every client already, and its anchor never comes back: the
	 * owning mod spawns it again on a fresh one.
	 */
	private void forgetUnloaded(ServerLevel level) {
		if (structures.isEmpty()) return;
		for (Iterator<Map.Entry<String, StructureState>> it = structures.entrySet().iterator(); it.hasNext();) {
			Map.Entry<String, StructureState> entry = it.next();
			Entity anchor = entry.getValue().anchorEntity;
			if (!anchor.isRemoved() || anchor.level() != level) continue;
			it.remove();
			pendingPoses.remove(entry.getKey());
			unlist(entry.getKey(), entry.getValue());
		}
	}

	/** An update that cannot wait for the tracker pass sends the held pose first. */
	private void sendPendingPose(String structureId, StructureState state) {
		if (pendingPoses.remove(structureId)) sendPose(structureId, state);
	}

	private void sendPose(String structureId, StructureState state) {
		StructurePose pose = state.pose;
		broadcastToTrackers(state.anchorEntity, new UpdateStructurePoseS2C(
			structureId, pose.x(), pose.y(), pose.z(), pose.yaw()));
	}

	@Override
	public void updateBlocks(String structureId, List<BlockEntry> added, List<RelPos> removed, Map<RelPos, BlockState> changed) {
		StructureState state = structures.get(structureId);
		if (state == null) return;
		sendPendingPose(structureId, state);

		Map<RelPos, CellsDrawing> drawn = new LinkedHashMap<>();
		Map<RelPos, CompoundTag> written = new LinkedHashMap<>();
		for (BlockEntry entry : added) {
			state.blocks.put(entry.pos(), entry.state());
			if (entry.drawing() != null) {
				state.drawings.put(entry.pos(), entry.drawing());
				drawn.put(entry.pos(), entry.drawing());
			} else {
				state.drawings.remove(entry.pos());
				drawn.remove(entry.pos());
			}
			if (entry.signWords() != null) {
				state.signs.put(entry.pos(), entry.signWords());
				written.put(entry.pos(), entry.signWords());
			} else {
				state.signs.remove(entry.pos());
				written.remove(entry.pos());
			}
		}
		for (RelPos pos : removed) {
			state.blocks.remove(pos);
			state.drawings.remove(pos);
			drawn.remove(pos);
			state.signs.remove(pos);
			written.remove(pos);
		}
		for (Map.Entry<RelPos, BlockState> entry : changed.entrySet()) state.blocks.put(entry.getKey(), entry.getValue());
		state.bound();

		List<StructureBlockEntry> addedWire = toWireEntries(added);
		List<StructureRelPos> removedWire = removed.stream()
			.map(p -> new StructureRelPos(p.x(), p.y(), p.z()))
			.toList();
		List<StructureBlockEntry> changedWire = changed.entrySet().stream()
			.map(e -> new StructureBlockEntry(e.getKey().x(), e.getKey().y(), e.getKey().z(), e.getValue()))
			.toList();

		broadcastToTrackers(state.anchorEntity, new UpdateStructureBlocksS2C(
			structureId, addedWire, removedWire, changedWire));
		sendDrawings(state.anchorEntity, structureId, drawn);
		sendSigns(state.anchorEntity, structureId, written);
	}

	@Override
	public void setVisible(String structureId, boolean visible) {
		StructureState state = structures.get(structureId);
		if (state == null || state.visible == visible) return;
		sendPendingPose(structureId, state);
		state.visible = visible;

		broadcastToTrackers(state.anchorEntity, new SetStructureVisibleS2C(structureId, visible));
		if (!visible && state.walkable) setDownStanders(structureId, state);
	}

	@Override
	public void setWalkable(String structureId, boolean walkable) {
		StructureState state = structures.get(structureId);
		if (state == null || state.walkable == walkable) return;
		state.walkable = walkable;
		list(this.walkable, structureId, state, walkable);

		SetStructureWalkableS2C packet = new SetStructureWalkableS2C(structureId, walkable);
		for (ServerPlayer player : PlayerLookup.tracking(state.anchorEntity)) {
			if (PandoricalApi.hasCapability(player, Capabilities.WALKABLE_STRUCTURES)) {
				ServerPlayNetworking.send(player, packet);
			}
		}
	}

	@Override
	public void setDry(String structureId, java.util.Collection<RelPos> cells) {
		StructureState state = structures.get(structureId);
		if (state == null) return;
		state.dry = new DryCells(cells);
		list(dry, structureId, state, !state.dry.isEmpty());

		SetStructureDryS2C packet = dryPacket(structureId, state.dry);
		for (ServerPlayer player : PlayerLookup.tracking(state.anchorEntity)) {
			if (PandoricalApi.hasCapability(player, Capabilities.DRY_STRUCTURES)) {
				ServerPlayNetworking.send(player, packet);
			}
		}
	}

	@Override
	public void setScale(String structureId, float scale) {
		if (!(scale > 0.0F) || Float.isInfinite(scale)) throw new IllegalArgumentException("a structure's scale must be above nought: " + scale);
		StructureState state = structures.get(structureId);
		if (state == null || state.scale == scale) return;
		state.scale = scale;

		justfatlard.pandorical.protocol.SetStructureScaleS2C packet = new justfatlard.pandorical.protocol.SetStructureScaleS2C(structureId, scale);
		for (ServerPlayer player : PlayerLookup.tracking(state.anchorEntity)) {
			if (PandoricalApi.hasCapability(player, Capabilities.SCALED_STRUCTURES)) {
				ServerPlayNetworking.send(player, packet);
			}
		}
	}

	@Override
	public void setTextureSpan(String structureId, int span) {
		if (span < 1) throw new IllegalArgumentException("a structure's texture span must be at least 1: " + span);
		StructureState state = structures.get(structureId);
		if (state == null || state.textureSpan == span) return;
		state.textureSpan = span;

		SetStructureTextureSpanS2C packet = new SetStructureTextureSpanS2C(structureId, span);
		for (ServerPlayer player : PlayerLookup.tracking(state.anchorEntity)) {
			if (ServerPlayNetworking.canSend(player, SetStructureTextureSpanS2C.TYPE)) ServerPlayNetworking.send(player, packet);
		}
	}

	private static SetStructureDryS2C dryPacket(String structureId, DryCells dry) {
		return new SetStructureDryS2C(structureId, dry.cells().stream()
			.map(p -> new StructureRelPos(p.x(), p.y(), p.z()))
			.toList());
	}

	@Override
	public void despawn(String structureId) {
		StructureState state = structures.remove(structureId);
		if (state == null) return;
		pendingPoses.remove(structureId);
		unlist(structureId, state);

		broadcastToTrackers(state.anchorEntity, new DespawnStructureS2C(structureId));
	}

	/** @hidden */
	public void handleStartTracking(Entity entity, ServerPlayer player) {
		if (entity instanceof ServerPlayer watched) sendStander(watched, player);
		if (!PandoricalApi.hasCapability(player, Capabilities.STRUCTURES)) return;
		for (String structureId : byAnchor.getOrDefault(entity, Set.of())) {
			StructureState state = structures.get(structureId);
			if (state != null && state.anchorEntity == entity) {
				ServerPlayNetworking.send(player, buildSpawnPacket(structureId, state));
				if (!state.drawings.isEmpty() && PandoricalApi.hasCapability(player, Capabilities.STRUCTURE_CELLS)) {
					new DrawingPackets(structureId, state.drawings).send(player);
				}
				if (!state.signs.isEmpty()) sendSigns(player, signPackets(structureId, state.signs));
				if (state.walkable && PandoricalApi.hasCapability(player, Capabilities.WALKABLE_STRUCTURES)) {
					ServerPlayNetworking.send(player, new SetStructureWalkableS2C(structureId, true));
				}
				if (!state.dry.isEmpty() && PandoricalApi.hasCapability(player, Capabilities.DRY_STRUCTURES)) {
					ServerPlayNetworking.send(player, dryPacket(structureId, state.dry));
				}
				if (state.scale != 1.0F && PandoricalApi.hasCapability(player, Capabilities.SCALED_STRUCTURES)) {
					ServerPlayNetworking.send(player, new justfatlard.pandorical.protocol.SetStructureScaleS2C(structureId, state.scale));
				}
				if (state.textureSpan != 1 && ServerPlayNetworking.canSend(player, SetStructureTextureSpanS2C.TYPE)) {
					ServerPlayNetworking.send(player, new SetStructureTextureSpanS2C(structureId, state.textureSpan));
				}
			}
		}
	}

	/** @hidden */
	public void handleStopTracking(Entity entity, ServerPlayer player) {
		if (!PandoricalApi.isAvailable(player)) return;
		for (String structureId : byAnchor.getOrDefault(entity, Set.of())) {
			StructureState state = structures.get(structureId);
			if (state != null && state.anchorEntity == entity) {
				ServerPlayNetworking.send(player, new DespawnStructureS2C(structureId));
			}
		}
	}

	private SpawnStructureS2C buildSpawnPacket(String structureId, StructureState state) {
		return new SpawnStructureS2C(
			structureId,
			toWireEntries(state.blocks),
			state.pose.x(), state.pose.y(), state.pose.z(), state.pose.yaw(),
			state.visible
		);
	}

	private List<StructureBlockEntry> toWireEntries(List<BlockEntry> entries) {
		return entries.stream()
			.map(e -> new StructureBlockEntry(e.pos().x(), e.pos().y(), e.pos().z(), e.state()))
			.toList();
	}

	private List<StructureBlockEntry> toWireEntries(Map<RelPos, BlockState> blocks) {
		return blocks.entrySet().stream()
			.map(e -> new StructureBlockEntry(e.getKey().x(), e.getKey().y(), e.getKey().z(), e.getValue()))
			.toList();
	}

	private void broadcastToTrackers(Entity anchorEntity, CustomPacketPayload packet) {
		for (ServerPlayer player : PlayerLookup.tracking(anchorEntity)) {
			if (PandoricalApi.hasCapability(player, Capabilities.STRUCTURES)) {
				ServerPlayNetworking.send(player, packet);
			}
		}
	}
}
