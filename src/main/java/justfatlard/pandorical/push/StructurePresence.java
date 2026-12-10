package justfatlard.pandorical.push;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import justfatlard.pandorical.api.PandoricalApi;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.server.level.ServerPlayer;

/**
 * Tells each player's richer ambience which structures they are inside, by id and by every tag
 * each is in, as {@code structure:minecraft:stronghold} and {@code structure:#minecraft:village}
 * set to 1: what a strand's {@code structure("...")} reads. And how near each structure within 96
 * blocks is, as {@code approach:minecraft:trail_ruins} from 0 at that distance to 1 at its edge:
 * what {@code approach("...")} reads. Only the client knows where it stands, and only the server
 * knows what was built there.
 */
public final class StructurePresence {
	private StructurePresence() {}

	private static final int EVERY = 40;
	private static final Map<UUID, Map<String, Float>> told = new HashMap<>();
	private static final int APPROACH = 96;
	/** Every other chunk is enough to meet a structure: each one marks every chunk its bounds cross. */
	private static final int CHUNK_STEP = 2;
	/** Nearness is told in tenths, so a step closer doesn't send a packet. */
	private static final float STEPS = 10.0F;

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % EVERY != 0) return;
			for (ServerPlayer player : server.getPlayerList().getPlayers()) tell(player);
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> told.remove(handler.getPlayer().getUUID()));
	}

	private static void tell(ServerPlayer player) {
		Map<String, Float> now = new HashMap<>();
		var level = player.level();
		var structures = level.structureManager();
		var registry = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
		BlockPos at = player.blockPosition();
		for (var structure : structures.getAllStructuresAt(at).keySet()) {
			// Null where the chunk only refers to a structure whose start is elsewhere and not inside it.
			var start = structures.getStructureAt(at, structure);
			if (start == null || start.getPieces().isEmpty()) continue;
			named(registry.wrapAsHolder(structure), "structure:", 1.0F, now);
		}
		Set<Map.Entry<Structure, Long>> seen = new HashSet<>();
		int reach = APPROACH / 16 + 1;
		ChunkPos centre = ChunkPos.containing(at);
		for (int dx = -reach; dx <= reach; dx += CHUNK_STEP) {
			for (int dz = -reach; dz <= reach; dz += CHUNK_STEP) {
				ChunkAccess chunk = level.getChunk(centre.x() + dx, centre.z() + dz, ChunkStatus.STRUCTURE_REFERENCES, false);
				if (chunk == null) continue;
				for (var refers : chunk.getAllReferences().entrySet()) {
					for (long origin : refers.getValue()) {
						if (!seen.add(Map.entry(refers.getKey(), origin))) continue;
						ChunkAccess home = level.getChunk(ChunkPos.getX(origin), ChunkPos.getZ(origin), ChunkStatus.STRUCTURE_STARTS, false);
						var start = home == null ? null : home.getStartForStructure(refers.getKey());
						if (start == null || start.getPieces().isEmpty()) continue;
						BoundingBox box = start.getBoundingBox();
						double x = Math.clamp(at.getX(), box.minX(), box.maxX()) - at.getX();
						double y = Math.clamp(at.getY(), box.minY(), box.maxY()) - at.getY();
						double z = Math.clamp(at.getZ(), box.minZ(), box.maxZ()) - at.getZ();
						float near = Math.round((1.0F - (float) Math.sqrt(x * x + y * y + z * z) / APPROACH) * STEPS) / STEPS;
						if (near > 0.0F) named(registry.wrapAsHolder(refers.getKey()), "approach:", near, now);
					}
				}
			}
		}
		Map<String, Float> was = told.getOrDefault(player.getUUID(), Map.of());
		if (was.equals(now)) return;
		for (String name : was.keySet()) if (!now.containsKey(name)) PandoricalApi.setAmbience(player, name, 0.0F);
		now.forEach((name, value) -> {
			if (!value.equals(was.get(name))) PandoricalApi.setAmbience(player, name, value);
		});
		told.put(player.getUUID(), now);
	}

	/** A structure's value under its id and every tag it is in, the nearest of each kind kept. */
	private static void named(Holder<Structure> holder, String prefix, float value, Map<String, Float> into) {
		holder.unwrapKey().ifPresent(key -> into.merge(prefix + key.identifier(), value, Math::max));
		holder.tags().forEach(tag -> into.merge(prefix + "#" + tag.location(), value, Math::max));
	}
}
