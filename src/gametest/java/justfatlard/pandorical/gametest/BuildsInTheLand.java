package justfatlard.pandorical.gametest;

import justfatlard.pandorical.api.CellsDrawing;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.client.cells.LandCells;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.renderer.v1.Renderer;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.MutableMesh;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * A build stood in a block with {@code BlockCellsApi} is among the quads the chunk is built from:
 * the faces between its cells left out, its colours and its water there, one texture cut across it
 * where it asks, turned and raised as it asks. It goes when it is cleared, and is not told to a
 * player who has not got its chunk until they have.
 */
public final class BuildsInTheLand implements FabricClientGameTest {
	private static final int ARRIVAL = 1200;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.waitFor(s -> PandoricalApi.isAvailable(connection.getServerPlayer()));
			server.runCommand("gamemode spectator @a");
			BlockPos at = server.computeOnServer(s -> connection.getServerPlayer().blockPosition()).above(6);
			Block block = BuiltInRegistries.BLOCK.getValue(Identifier.parse(GateContent.HOLLOW_ID));
			check(block != Blocks.AIR, "the test's block is gone");
			server.runOnServer(s -> s.overworld().setBlockAndUpdate(at, block.defaultBlockState()));
			context.waitTicks(5);
			int own = quads(context, at).size();

			BlockState stone = Blocks.STONE.defaultBlockState();
			// Two stones side by side, on the floor and in the north-west corner of a grid of four.
			set(context, server, at, new CellsDrawing(4, 1, List.of(stone), row(4, 1, 1), 0, 0));
			List<Quad> pair = built(context, at, own);
			check(pair.size() == 10, "two stones side by side are " + pair.size() + " faces, not 10: the two between them show, or some are missing");
			check(span(pair, 0)[0] == 0 && span(pair, 0)[1] == 0.5F && span(pair, 1)[1] == 0.25F && span(pair, 2)[1] == 0.25F, "two stones of a grid of four do not fill two quarters of the block");
			check(pair.stream().filter(quad -> quad.cull == Direction.DOWN).count() == 2, "the faces on the block's floor are not hidden by a block under it");
			check(pair.stream().noneMatch(quad -> quad.cull == Direction.UP), "a face a quarter of the way up is hidden by the block above");

			// Turned a quarter clockwise the row along the north side runs down the east; raised it starts halfway up.
			set(context, server, at, new CellsDrawing(4, 1, List.of(stone), row(4, 1, 1), 0.5F, 1));
			List<Quad> turned = built(context, at, own);
			check(span(turned, 0)[0] == 0.75F && span(turned, 2)[1] == 0.5F && span(turned, 1)[0] == 0.5F, "turned and raised, it stands somewhere else");

			// One copy of the texture across the build: each stone takes a quarter of the sprite's width, not all of it.
			set(context, server, at, new CellsDrawing(4, 1, List.of(stone), row(4, 1), 0, 0, 4));
			float cut = built(context, at, own).getFirst().texture;
			set(context, server, at, new CellsDrawing(4, 1, List.of(stone), row(4, 1), 0, 0));
			float whole = built(context, at, own).getFirst().texture;
			check(Math.abs(cut * 4 - whole) < 1.0E-5F, "with one texture across four cells, a cell takes " + cut + " of the atlas, against " + whole + " for a texture of its own");

			// Water in a slab: the slab's six faces, and the water's over and round it, seen through.
			BlockState wet = Blocks.STONE_SLAB.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, true);
			set(context, server, at, new CellsDrawing(4, 1, List.of(wet.setValue(SlabBlock.WATERLOGGED, false)), row(4, 1), 0, 0));
			int dry = built(context, at, own).size();
			set(context, server, at, new CellsDrawing(4, 1, List.of(wet), row(4, 1), 0, 0));
			List<Quad> soaked = built(context, at, own);
			check(soaked.size() == dry + 6, "a slab in water is " + (soaked.size() - dry) + " faces more than a dry one, not the water's 6");
			check(soaked.stream().filter(quad -> quad.layer == ChunkSectionLayer.TRANSLUCENT).count() == 6, "the water is not see-through");
			check(soaked.stream().filter(quad -> quad.layer == ChunkSectionLayer.TRANSLUCENT).allMatch(quad -> (quad.colour & 0xFFFFFF) != 0xFFFFFF), "the water has no colour from the land");
			set(context, server, at, new CellsDrawing(4, 1, List.of(Blocks.OAK_LEAVES.defaultBlockState()), row(4, 1), 0, 0));
			check(built(context, at, own).stream().anyMatch(quad -> (quad.colour & 0xFFFFFF) != 0xFFFFFF), "leaves have no colour from the land");

			// Two builds in one block, then none.
			set(context, server, at, new CellsDrawing(4, 1, List.of(stone), row(4, 1), 0, 0), new CellsDrawing(4, 1, List.of(stone), row(4, 1), 0.5F, 0));
			check(built(context, at, own).size() == 12, "two builds in one block are not both drawn");
			server.runOnServer(s -> PandoricalApi.blockCells().clearCells(s.overworld(), at));
			context.waitTicks(10);
			check(quads(context, at).size() == own, "a cleared build is still drawn");

			// Out of view: not told until the chunk is, and told of what it is by then.
			BlockPos far = at.offset(2048, 0, 2048);
			server.runCommand("forceload add " + far.getX() + " " + far.getZ());
			server.runOnServer(s -> {
				s.overworld().getChunk(far);
				s.overworld().setBlockAndUpdate(far, block.defaultBlockState());
				PandoricalApi.blockCells().setCells(s.overworld(), far, List.of(new CellsDrawing(4, 1, List.of(stone), row(4, 1, 1), 0, 0)));
			});
			context.waitTicks(10);
			check(context.computeOnClient(client -> LandCells.drawnIn(far)) == 0, "a build two thousand blocks off was sent");
			tp(server, far);
			context.waitFor(client -> LandCells.drawnIn(far) == 1, ARRIVAL);
			tp(server, at);
			context.waitFor(client -> LandCells.drawnIn(far) == 0, ARRIVAL);
			server.runOnServer(s -> PandoricalApi.blockCells().clearCells(s.overworld(), far));
			tp(server, far);
			context.waitFor(client -> client.level.getBlockState(far).is(block), ARRIVAL);
			context.waitTicks(10);
			check(context.computeOnClient(client -> LandCells.drawnIn(far)) == 0, "a build cleared while the player was away came back");
			server.runCommand("forceload remove " + far.getX() + " " + far.getZ());
		}
		System.out.println("[pandorical-test] builds in the land passed");
	}

	/** Cells along the north side of the lowest layer, from the west. */
	private static byte[] row(int n, int... cells) {
		byte[] out = new byte[n * n];
		for (int i = 0; i < cells.length; i++) out[i] = (byte) cells[i];
		return out;
	}

	private static void set(ClientGameTestContext context, TestServerContext server, BlockPos at, CellsDrawing... drawings) {
		server.runOnServer(s -> PandoricalApi.blockCells().setCells(s.overworld(), at, List.of(drawings)));
		context.waitTicks(10);
	}

	private static List<Quad> built(ClientGameTestContext context, BlockPos at, int own) {
		List<Quad> all = quads(context, at);
		return all.subList(own, all.size());
	}

	private record Quad(float[] low, float[] high, Direction cull, ChunkSectionLayer layer, int colour, float texture) {
		static Quad of(QuadView quad) {
			float[] low = {9, 9, 9}, high = {-9, -9, -9};
			float left = 9, right = -9;
			for (int i = 0; i < 4; i++) {
				for (int axis = 0; axis < 3; axis++) {
					low[axis] = Math.min(low[axis], quad.posByIndex(i, axis));
					high[axis] = Math.max(high[axis], quad.posByIndex(i, axis));
				}
				left = Math.min(left, quad.u(i));
				right = Math.max(right, quad.u(i));
			}
			return new Quad(low, high, quad.cullFace(), quad.chunkLayer(), quad.color(0), right - left);
		}
	}

	private static float[] span(List<Quad> quads, int axis) {
		float low = 9, high = -9;
		for (Quad quad : quads) {
			low = Math.min(low, quad.low[axis]);
			high = Math.max(high, quad.high[axis]);
		}
		return new float[] {low, high};
	}

	/** What the chunk builder is handed for this block, before it lights it. */
	private static List<Quad> quads(ClientGameTestContext context, BlockPos at) {
		return context.computeOnClient(client -> {
			BlockState state = client.level.getBlockState(at);
			MutableMesh mesh = Renderer.get().mutableMesh();
			Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(state)
				.emitQuads(mesh.emitter(), client.level, at, state, RandomSource.create(0), face -> false);
			List<Quad> out = new ArrayList<>();
			mesh.forEach(quad -> out.add(Quad.of(quad)));
			return out;
		});
	}

	private static void tp(TestServerContext server, BlockPos to) {
		server.runOnServer(s -> s.getPlayerList().getPlayers().forEach(player ->
			player.teleportTo(s.overworld(), to.getX() + 0.5, to.getY() + 3, to.getZ() + 0.5, Set.of(), 0, 60, true)));
	}

	private static void check(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}
}
