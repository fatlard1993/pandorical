package justfatlard.pandorical.portal;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import justfatlard.pandorical.api.PandoricalApi;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.entity.vehicle.DismountHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The End's exit portal sends a player back beside the End portal they came in by, rather than to
 * their bed. A bed is wherever they last slept, which can be a world the End never led from: one
 * that only leads back to the End is a loop with no way out.
 */
public final class EndReturn {
	private EndReturn() {}

	/** Room enough to step off a stronghold's frame ring, which stands two blocks from the portal's middle. */
	private static final int REACH = 3;

	public static boolean enabled(MinecraftServer server) {
		Boolean chosen = Entries.get(server).chosen;
		return chosen != null && chosen;
	}

	public static void choose(MinecraftServer server, boolean on) {
		Entries entries = Entries.get(server);
		entries.chosen = on;
		entries.setDirty();
	}

	/** A player went into the End by the portal block at {@code entry}. */
	public static void remember(ServerLevel from, ServerPlayer player, BlockPos entry) {
		if (from.dimension() == Level.END || !enabled(from.getServer())) return;
		Entries entries = Entries.get(from.getServer());
		GlobalPos portal = GlobalPos.of(from.dimension(), entry.immutable());
		if (portal.equals(entries.portals.put(player.getUUID(), portal))) return;
		entries.setDirty();
	}

	/** Beside the portal this player came in by, or null to leave the trip home to vanilla. */
	public static @Nullable TeleportTransition home(ServerLevel end, ServerPlayer player) {
		MinecraftServer server = end.getServer();
		if (!enabled(server)) return null;
		Entries entries = Entries.get(server);
		GlobalPos portal = entries.portals.get(player.getUUID());
		if (portal == null) return null;
		ServerLevel level = server.getLevel(portal.dimension());
		if (level == null || !level.getBlockState(portal.pos()).is(Blocks.END_PORTAL)) {
			entries.portals.remove(player.getUUID());
			entries.setDirty();
			return null;
		}
		Vec3 spot = besidePortal(level, portal.pos());
		if (spot == null || PandoricalApi.visits().teleportRefusal(player, level, spot) != null) return null;

		Vec3 middle = Vec3.atBottomCenterOf(middleOf(level, portal.pos()));
		// Facing away from the portal: a step forward is a step away from it, not back in.
		float yaw = (float) (Mth.atan2(spot.z - middle.z, spot.x - middle.x) * Mth.RAD_TO_DEG) - 90F;
		return new TeleportTransition(level, spot, Vec3.ZERO, yaw, 0F, Relative.DELTA,
			TeleportTransition.PLAY_PORTAL_SOUND.then(TeleportTransition.PLACE_PORTAL_TICKET));
	}

	/** The nearest spot a player can stand on whose body touches no End portal, or null. */
	private static @Nullable Vec3 besidePortal(ServerLevel level, BlockPos portal) {
		BlockPos middle = middleOf(level, portal);
		List<BlockPos> candidates = new ArrayList<>();
		for (BlockPos pos : BlockPos.betweenClosed(middle.offset(-REACH, -1, -REACH), middle.offset(REACH, 2, REACH))) {
			candidates.add(pos.immutable());
		}
		candidates.sort(Comparator.comparingDouble(pos -> pos.distSqr(middle)));
		for (BlockPos pos : candidates) {
			if (level.getBlockState(pos).is(Blocks.END_PORTAL)) continue;
			Vec3 spot = DismountHelper.findSafeDismountLocation(EntityTypes.PLAYER, level, pos, false);
			if (spot == null) continue;
			boolean touchesPortal = level.getBlockStates(EntityTypes.PLAYER.getDimensions().makeBoundingBox(spot).inflate(0.1))
				.anyMatch(state -> state.is(Blocks.END_PORTAL));
			if (!touchesPortal) return spot;
		}
		return null;
	}

	/** The middle of the portal's sheet, so a frame's sides are all one distance from it. */
	private static BlockPos middleOf(ServerLevel level, BlockPos portal) {
		int minX = portal.getX(), maxX = portal.getX(), minZ = portal.getZ(), maxZ = portal.getZ();
		for (BlockPos pos : BlockPos.betweenClosed(portal.offset(-2, 0, -2), portal.offset(2, 0, 2))) {
			if (!level.getBlockState(pos).is(Blocks.END_PORTAL)) continue;
			minX = Math.min(minX, pos.getX());
			maxX = Math.max(maxX, pos.getX());
			minZ = Math.min(minZ, pos.getZ());
			maxZ = Math.max(maxZ, pos.getZ());
		}
		return new BlockPos((minX + maxX) / 2, portal.getY(), (minZ + maxZ) / 2);
	}

	/** Whether the rule is on, and the End portal each player last went in by. */
	static final class Entries extends SavedData {
		private record Entry(UUID player, GlobalPos portal) {
			static final Codec<Entry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
				UUIDUtil.CODEC.fieldOf("player").forGetter(Entry::player),
				GlobalPos.CODEC.fieldOf("portal").forGetter(Entry::portal)
			).apply(instance, Entry::new));
		}

		private record Stored(List<Entry> entries, Optional<Boolean> chosen) {
			static final Codec<Stored> CODEC = RecordCodecBuilder.create(instance -> instance.group(
				Entry.CODEC.listOf().optionalFieldOf("entries", List.of()).forGetter(Stored::entries),
				Codec.BOOL.optionalFieldOf("chosen").forGetter(Stored::chosen)
			).apply(instance, Stored::new));
		}

		static final Codec<Entries> CODEC = Stored.CODEC.xmap(Entries::fromStored, Entries::toStored);
		private static final SavedDataType<Entries> TYPE = new SavedDataType<>(
			Identifier.fromNamespaceAndPath("pandorical", "end_returns"), Entries::new, CODEC, DataFixTypes.LEVEL);

		final Map<UUID, GlobalPos> portals = new HashMap<>();
		Boolean chosen;

		static Entries get(MinecraftServer server) {
			return server.overworld().getDataStorage().computeIfAbsent(TYPE);
		}

		private static Entries fromStored(Stored stored) {
			Entries entries = new Entries();
			for (Entry entry : stored.entries()) entries.portals.put(entry.player(), entry.portal());
			entries.chosen = stored.chosen().orElse(null);
			return entries;
		}

		private Stored toStored() {
			List<Entry> list = new ArrayList<>();
			portals.forEach((player, portal) -> list.add(new Entry(player, portal)));
			return new Stored(list, Optional.ofNullable(chosen));
		}
	}
}
