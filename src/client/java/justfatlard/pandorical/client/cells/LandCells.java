package justfatlard.pandorical.client.cells;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import justfatlard.pandorical.Pandorical;
import justfatlard.pandorical.protocol.BlockCellsS2C;
import justfatlard.pandorical.protocol.CellDesignsS2C;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The builds the server has stood in blocks of the land, for the chunk builders to draw
 * ({@link LandModel}). Kept on the client's thread; what a chunk builder reads is {@link #drawn}
 * alone, where a build appears only once it is baked, so a builder never waits for one.
 */
public final class LandCells {
	private LandCells() {}

	private record Bake(UUID design, float lift, int turns, int textureSpan) {
		static Bake of(BlockCellsS2C.Stand stand) {
			return new Bake(stand.design(), stand.lift(), stand.turns(), stand.textureSpan());
		}
	}

	private static final Map<UUID, CellDesignsS2C.Design> designs = new HashMap<>();
	/** Packed chunk, then packed position. */
	private static final Long2ObjectOpenHashMap<Long2ObjectOpenHashMap<List<BlockCellsS2C.Stand>>> stands = new Long2ObjectOpenHashMap<>();
	private static final Map<Bake, CompletableFuture<BakedCells>> baked = new HashMap<>();
	/** The models what is baked was baked from; others since, after a reload, and it is all baked again. */
	private static @Nullable BlockStateModelSet bakedFrom;
	private static boolean bakedCutoutLeaves;

	private static final Map<Long, List<BakedCells>> drawn = new ConcurrentHashMap<>();
	/** Asked for every block of a mod's in every chunk built, so one field answers when there are none. */
	private static volatile boolean any;

	static @Nullable List<BakedCells> at(BlockPos pos) {
		return any ? drawn.get(pos.asLong()) : null;
	}

	public static void apply(CellDesignsS2C payload) {
		for (CellDesignsS2C.Design design : payload.designs()) designs.put(design.id(), design);
	}

	public static void apply(BlockCellsS2C payload) {
		Minecraft client = Minecraft.getInstance();
		if (client.level == null || !client.level.dimension().identifier().equals(payload.dimension())) return;
		LongOpenHashSet changed = new LongOpenHashSet();
		if (payload.replace()) {
			var before = stands.remove(payload.chunk());
			if (before != null) changed.addAll(before.keySet());
		}
		for (BlockCellsS2C.Entry entry : payload.entries()) {
			changed.add(entry.pos());
			if (!entry.stands().isEmpty()) {
				stands.computeIfAbsent(payload.chunk(), k -> new Long2ObjectOpenHashMap<>()).put(entry.pos(), entry.stands());
			} else if (stands.get(payload.chunk()) instanceof Long2ObjectOpenHashMap<List<BlockCellsS2C.Stand>> inChunk) {
				inChunk.remove(entry.pos());
				if (inChunk.isEmpty()) stands.remove(payload.chunk());
			}
		}
		draw(payload.chunk(), changed);
	}

	/** Once every build these blocks hold is baked, all of them at once, so each part of the chunk is built again once. */
	private static void draw(long chunk, LongOpenHashSet changed) {
		Minecraft client = Minecraft.getInstance();
		checkModels(client);
		var inChunk = stands.get(chunk);
		List<CompletableFuture<BakedCells>> wanted = new ArrayList<>();
		if (inChunk != null) for (long pos : changed) {
			List<BlockCellsS2C.Stand> here = inChunk.get(pos);
			if (here != null) for (BlockCellsS2C.Stand stand : here) wanted.add(bakedFor(stand));
		}
		CompletableFuture<?> all = CompletableFuture.allOf(wanted.toArray(CompletableFuture[]::new));
		if (all.isDone()) show(chunk, changed);
		else all.whenComplete((done, failed) -> client.execute(() -> show(chunk, changed)));
	}

	private static CompletableFuture<BakedCells> bakedFor(BlockCellsS2C.Stand stand) {
		return baked.computeIfAbsent(Bake.of(stand), bake -> {
			CellDesignsS2C.Design design = designs.get(bake.design());
			if (design == null) return CompletableFuture.failedFuture(new IllegalStateException("no build " + bake.design()));
			BlockStateModelSet models = bakedFrom;
			return CompletableFuture.supplyAsync(() -> BakedCells.bake(design, bake.lift(), bake.turns(), bake.textureSpan(), models), Util.backgroundExecutor())
				.whenComplete((done, failed) -> {
					if (failed != null) Pandorical.LOGGER.warn("[pandorical] a build in the land could not be baked, and is not drawn", failed);
				});
		});
	}

	private static void show(long chunk, LongOpenHashSet changed) {
		Minecraft client = Minecraft.getInstance();
		var inChunk = stands.get(chunk);
		LongOpenHashSet sections = new LongOpenHashSet();
		for (long pos : changed) {
			List<BlockCellsS2C.Stand> here = inChunk == null ? null : inChunk.get(pos);
			List<BakedCells> ready = new ArrayList<>();
			if (here != null) for (BlockCellsS2C.Stand stand : here) {
				CompletableFuture<BakedCells> bake = bakedFor(stand);
				if (bake.isDone() && !bake.isCompletedExceptionally()) ready.add(bake.join());
			}
			if (ready.isEmpty()) drawn.remove(pos);
			else drawn.put(pos, List.copyOf(ready));
			sections.add(SectionPos.blockToSection(pos));
		}
		any = !drawn.isEmpty();
		if (client.level == null) return;
		for (long section : sections) {
			int x = SectionPos.x(section), y = SectionPos.y(section), z = SectionPos.z(section);
			client.level.setSectionRangeDirty(x, y, z, x, y, z);
		}
	}

	private static void checkModels(Minecraft client) {
		BlockStateModelSet models = client.getModelManager().getBlockStateModelSet();
		boolean cutoutLeaves = client.options.cutoutLeaves().get();
		if (models == bakedFrom && cutoutLeaves == bakedCutoutLeaves) return;
		bakedFrom = models;
		bakedCutoutLeaves = cutoutLeaves;
		baked.clear();
		for (long chunk : stands.keySet().toLongArray()) draw(chunk, new LongOpenHashSet(stands.get(chunk).keySet()));
	}

	/** What nothing in view holds any more is let go this often; its design is kept, as the server sends it once. */
	private static final int SWEEP_TICKS = 600;
	private static int sinceSwept;

	/** Once per client tick. */
	public static void tick(Minecraft client) {
		if (!stands.isEmpty()) checkModels(client);
		if (++sinceSwept < SWEEP_TICKS || baked.isEmpty()) return;
		sinceSwept = 0;
		Set<Bake> used = new HashSet<>();
		for (var inChunk : stands.values()) for (var here : inChunk.values()) for (BlockCellsS2C.Stand stand : here) used.add(Bake.of(stand));
		baked.keySet().retainAll(used);
	}

	public static void forgetChunk(long chunk) {
		var gone = stands.remove(chunk);
		if (gone == null) return;
		for (long pos : gone.keySet()) drawn.remove(pos);
		any = !drawn.isEmpty();
	}

	public static void forgetWorlds() {
		stands.clear();
		drawn.clear();
		any = false;
	}

	public static void clear() {
		forgetWorlds();
		designs.clear();
		baked.clear();
		bakedFrom = null;
	}

	/** How many builds are drawn in this block, for the gametests. */
	public static int drawnIn(BlockPos pos) {
		List<BakedCells> here = at(pos);
		return here == null ? 0 : here.size();
	}

	/** Quads the builds standing now put in the land's meshes, for the gametests. */
	public static long quads() {
		return drawn.values().stream().flatMap(List::stream).mapToLong(BakedCells::quads).sum();
	}
}
