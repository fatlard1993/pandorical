package justfatlard.pandorical.push;

import justfatlard.pandorical.api.BlockCellsApi;
import justfatlard.pandorical.api.Capabilities;
import justfatlard.pandorical.api.CellsDrawing;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.protocol.BlockCellsS2C;
import justfatlard.pandorical.protocol.CellDesignsS2C;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Builds drawn as part of the land, per world and chunk, told as {@link BlockShapes} tells shapes.
 * What stands in a block names its design, and a design goes to each player ahead of the first
 * block that names it. On the server thread throughout.
 */
public final class BlockCells implements BlockCellsApi {
	public static final BlockCells INSTANCE = new BlockCells();

	/** A build some block holds, and how many hold it: forgotten with the last of them. */
	private static final class Design {
		final UUID id;
		final CellsDrawing drawing;
		int uses;

		Design(UUID id, CellsDrawing drawing) {
			this.id = id;
			this.drawing = drawing;
		}
	}

	private record Stand(Design design, float lift, int turns, int textureSpan) {}

	/** World, then packed chunk, then packed position. */
	private final Map<ResourceKey<Level>, Map<Long, Map<Long, List<Stand>>>> stands = new HashMap<>();
	/** By the drawing neither turned, raised nor spanned. */
	private final Map<CellsDrawing, Design> designs = new HashMap<>();
	private final Map<UUID, Set<UUID>> told = new HashMap<>();

	private BlockCells() {}

	@Override
	public void setCells(ServerLevel level, BlockPos pos, List<CellsDrawing> drawings) {
		if (drawings.isEmpty()) throw new IllegalArgumentException("a block needs at least one build; clear it instead");
		List<Stand> now = new ArrayList<>(drawings.size());
		for (CellsDrawing drawing : drawings) now.add(new Stand(take(drawing), drawing.lift(), drawing.turns(), drawing.textureSpan()));
		long chunk = ChunkPos.pack(pos);
		List<Stand> was = stands.computeIfAbsent(level.dimension(), k -> new HashMap<>())
			.computeIfAbsent(chunk, k -> new HashMap<>())
			.put(pos.asLong(), now);
		if (was != null) letGo(was);
		if (!now.equals(was)) tell(level, chunk, pos.asLong(), now);
	}

	@Override
	public void clearCells(ServerLevel level, BlockPos pos) {
		Map<Long, Map<Long, List<Stand>>> inLevel = stands.get(level.dimension());
		if (inLevel == null) return;
		long chunk = ChunkPos.pack(pos);
		Map<Long, List<Stand>> inChunk = inLevel.get(chunk);
		List<Stand> was = inChunk == null ? null : inChunk.remove(pos.asLong());
		if (was == null) return;
		if (inChunk.isEmpty()) inLevel.remove(chunk);
		letGo(was);
		tell(level, chunk, pos.asLong(), List.of());
	}

	/** The capability, not just the channel: it is what the block's mod asks before showing the build some other way. */
	@Override
	public boolean draws(ServerPlayer player) {
		return PandoricalApi.hasCapability(player, Capabilities.BLOCK_CELLS);
	}

	private Design take(CellsDrawing drawing) {
		CellsDrawing plain = drawing.turns() == 0 && drawing.lift() == 0 && drawing.textureSpan() == 1 ? drawing
			: new CellsDrawing(drawing.n(), drawing.height(), drawing.palette(), drawing.cells(), 0, 0);
		Design design = designs.computeIfAbsent(plain, k -> new Design(BuildName.of(k), k));
		design.uses++;
		return design;
	}

	private void letGo(List<Stand> gone) {
		for (Stand stand : gone) if (--stand.design().uses == 0) designs.remove(stand.design().drawing);
	}

	/** @hidden */
	public void clear() {
		stands.clear();
		designs.clear();
		told.clear();
	}

	/** @hidden */
	public void forget(ServerPlayer player) {
		told.remove(player.getUUID());
	}

	/** For a player now in a world, or whose client has just said what it reads: the chunks it already has. */
	public void sendAll(ServerPlayer player) {
		ServerLevel level = player.level();
		Map<Long, Map<Long, List<Stand>>> inLevel = stands.get(level.dimension());
		if (inLevel == null || !draws(player)) return;
		for (long chunk : inLevel.keySet()) if (Watching.has(player, chunk)) sendChunk(player, level, chunk);
	}

	/** @hidden As this chunk is sent to the player: every build in it, if there are any. */
	public void sendChunk(ServerPlayer player, ServerLevel level, long chunk) {
		Map<Long, Map<Long, List<Stand>>> inLevel = stands.get(level.dimension());
		Map<Long, List<Stand>> inChunk = inLevel == null ? null : inLevel.get(chunk);
		if (inChunk != null && draws(player)) send(player, level, chunk, true, inChunk);
	}

	private void tell(ServerLevel level, long chunk, long pos, List<Stand> now) {
		for (ServerPlayer player : level.players()) {
			if (draws(player) && Watching.has(player, chunk)) send(player, level, chunk, false, Map.of(pos, now));
		}
	}

	/** Well under the most a payload may be. */
	private static final int PART_BYTES = 256 * 1024, PART_ENTRIES = 4096;

	private void send(ServerPlayer player, ServerLevel level, long chunk, boolean replace, Map<Long, List<Stand>> changed) {
		sendDesigns(player, changed);
		List<BlockCellsS2C.Entry> entries = new ArrayList<>(changed.size());
		changed.forEach((pos, stands) -> entries.add(new BlockCellsS2C.Entry(pos,
			stands.stream().map(stand -> new BlockCellsS2C.Stand(stand.design().id, stand.lift(), stand.turns(), stand.textureSpan())).toList())));
		// Only the first part replaces; the rest add to it.
		for (int from = 0; from < entries.size(); from += PART_ENTRIES) {
			ServerPlayNetworking.send(player, new BlockCellsS2C(level.dimension().identifier(), chunk, replace && from == 0,
				List.copyOf(entries.subList(from, Math.min(entries.size(), from + PART_ENTRIES)))));
		}
	}

	private void sendDesigns(ServerPlayer player, Map<Long, List<Stand>> named) {
		Set<UUID> known = told.computeIfAbsent(player.getUUID(), k -> new HashSet<>());
		List<CellDesignsS2C.Design> part = new ArrayList<>();
		int bytes = 0;
		for (List<Stand> stands : named.values()) for (Stand stand : stands) {
			if (!known.add(stand.design().id)) continue;
			CellsDrawing drawing = stand.design().drawing;
			if (bytes + drawing.weight() > PART_BYTES && !part.isEmpty()) {
				ServerPlayNetworking.send(player, new CellDesignsS2C(List.copyOf(part)));
				part.clear();
				bytes = 0;
			}
			part.add(new CellDesignsS2C.Design(stand.design().id, drawing.n(), drawing.height(), drawing.palette(), drawing.cells()));
			bytes += drawing.weight();
		}
		if (!part.isEmpty()) ServerPlayNetworking.send(player, new CellDesignsS2C(List.copyOf(part)));
	}
}
