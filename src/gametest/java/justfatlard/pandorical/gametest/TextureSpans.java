package justfatlard.pandorical.gametest;

import justfatlard.pandorical.client.structure.TextureSpan;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.block.state.properties.StairsShape;
import net.minecraft.world.level.block.state.properties.WallSide;

import java.util.ArrayList;
import java.util.List;

/**
 * One copy of a texture cut across a build's blocks, each check paired with the way it could go
 * wrong: a cube, a slab and a log on its side each have every face cut, a quarter of the texture
 * to a block at a span of four and turned as the model turns it, never stretched or turned some
 * other way; neighbouring blocks meet with no seam, the texture running on from one into the
 * next; stairs, fences and walls are cut on every face and iron bars, a ladder and an anvil on
 * none, never some of each; a span of one leaves every quad as it is; and a torch, a picture rather than a slice of
 * its block, keeps its own texture whole, its crossed planes reaching across the block though they do.
 */
public final class TextureSpans implements FabricClientGameTest {
	private static final int SPAN = 4;
	private static final float CLOSE = 1.0E-4F;

	@Override
	public void runTest(ClientGameTestContext context) {
		context.runOnClient(client -> {
			List<String> wrong = new ArrayList<>();
			sliced("stone", Blocks.STONE.defaultBlockState(), 6, wrong);
			sliced("a bottom slab", Blocks.OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM), 6, wrong);
			sliced("a log on its side", Blocks.OAK_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.X), 6, wrong);
			all("stairs", Blocks.OAK_STAIRS.defaultBlockState(), wrong);
			all("corner stairs", Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.SHAPE, StairsShape.INNER_LEFT), wrong);
			all("a fence post", Blocks.OAK_FENCE.defaultBlockState(), wrong);
			all("a fence with rails", Blocks.OAK_FENCE.defaultBlockState().setValue(FenceBlock.EAST, true).setValue(FenceBlock.NORTH, true), wrong);
			all("a wall", Blocks.COBBLESTONE_WALL.defaultBlockState().setValue(WallBlock.EAST, WallSide.LOW), wrong);
			all("a fence gate", Blocks.OAK_FENCE_GATE.defaultBlockState(), wrong);
			none("iron bars", Blocks.IRON_BARS.defaultBlockState().setValue(IronBarsBlock.EAST, true), wrong);
			for (DoubleBlockHalf half : DoubleBlockHalf.values()) none("the " + half + " half of a door", Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.HALF, half), wrong);
			none("a trapdoor with holes", Blocks.OAK_TRAPDOOR.defaultBlockState(), wrong);
			none("a trapdoor without", Blocks.SPRUCE_TRAPDOOR.defaultBlockState(), wrong);
			none("a ladder", Blocks.LADDER.defaultBlockState(), wrong);
			none("an anvil", Blocks.ANVIL.defaultBlockState(), wrong);
			for (BakedQuad quad : quads(Blocks.STONE.defaultBlockState())) {
				if (TextureSpan.project(quad, TextureSpan.bounds(Blocks.STONE.defaultBlockState()), 1, 2, 3, 1) != quad) wrong.add("a span of one changed a stone quad");
			}
			for (BakedQuad quad : quads(Blocks.TORCH.defaultBlockState())) {
				if (TextureSpan.project(quad, TextureSpan.bounds(Blocks.TORCH.defaultBlockState()), 1, 2, 3, SPAN) != quad) wrong.add("a torch's " + quad.direction() + " quad was cut across the span: a picture is not a slice of its block");
			}
			if (!wrong.isEmpty()) throw new AssertionError(String.join("; ", wrong));
		});
		if (!Smoke.full()) return;
		// Which panes are glass is a tag, and there are none until a world is open.
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			world.getConnection().waitForChunksRender();
			context.runOnClient(client -> {
				List<String> wrong = new ArrayList<>();
				BlockState pane = Blocks.GLASS_PANE.defaultBlockState().setValue(IronBarsBlock.EAST, true).setValue(IronBarsBlock.WEST, true);
				all("a glass pane", pane, wrong);
				if (!wrong.isEmpty()) throw new AssertionError(String.join("; ", wrong));
			});
		}
	}

	/** Every face is cut, the small ones with the large, or the block shows its texture at two scales. */
	private static void all(String what, BlockState state, List<String> wrong) {
		int whole = left(state), of = quads(state).size();
		if (of == 0 || whole > 0) wrong.add(what + ": " + whole + " of " + of + " faces were left whole beside others cut across the span");
	}

	private static void none(String what, BlockState state, List<String> wrong) {
		int whole = left(state), of = quads(state).size();
		if (of == 0 || whole < of) wrong.add(what + ": " + (of - whole) + " of " + of + " faces were cut across the span, a part of a picture each");
	}

	private static int left(BlockState state) {
		int left = 0;
		for (BakedQuad quad : quads(state)) if (TextureSpan.project(quad, TextureSpan.bounds(state), 1, 2, 3, SPAN) == quad) left++;
		return left;
	}

	/** Every face of this block cut across the span, at a quarter, turned as its model turns it, and seamless between neighbours. */
	private static void sliced(String what, BlockState state, int faces, List<String> wrong) {
		List<BakedQuad> quads = quads(state);
		if (quads.size() != faces) wrong.add(what + " has " + quads.size() + " quads, not the " + faces + " this test reads");
		var within = TextureSpan.bounds(state);
		for (BakedQuad quad : quads) {
			BakedQuad cut = TextureSpan.project(quad, within, 1, 2, 3, SPAN);
			if (cut == quad) {
				wrong.add(what + "'s " + quad.direction() + " face was left whole: it is a slice of its block");
				continue;
			}
			// Every edge of the quad a quarter as long on the sprite, in the same direction: neither stretched nor turned.
			for (int i = 1; i < 4; i++) {
				float du = u(quad, i) - u(quad, 0), dv = v(quad, i) - v(quad, 0);
				float cu = u(cut, i) - u(cut, 0), cv = v(cut, i) - v(cut, 0);
				if (Math.abs(cu - du / SPAN) > CLOSE || Math.abs(cv - dv / SPAN) > CLOSE) {
					wrong.add(what + "'s " + quad.direction() + " face is not its own texture at a quarter, turned as it was");
					break;
				}
			}
			seamless(what, quad, within, wrong);
		}
	}

	/** Each corner of a face drawn in one block is drawn with the same texture spot in the block beside it, where they meet. */
	private static void seamless(String what, BakedQuad quad, net.minecraft.world.phys.AABB within, List<String> wrong) {
		Direction.Axis normal = quad.direction().getAxis();
		for (Direction.Axis along : Direction.Axis.values()) {
			if (along == normal) continue;
			BakedQuad here = TextureSpan.project(quad, within, 1, 1, 1, SPAN);
			BakedQuad next = TextureSpan.project(quad, within, along.choose(2, 1, 1), along.choose(1, 2, 1), along.choose(1, 1, 2), SPAN);
			for (int i = 0; i < 4; i++) {
				if (coordinate(quad, i, along) < 1 - CLOSE) continue;
				// This corner, on the far side of the block, is where the next block's matching corner starts.
				for (int j = 0; j < 4; j++) {
					if (coordinate(quad, j, along) > CLOSE || !sameOtherwise(quad, i, j, along)) continue;
					if (Math.abs(u(here, i) - u(next, j)) > CLOSE || Math.abs(v(here, i) - v(next, j)) > CLOSE) {
						wrong.add(what + "'s " + quad.direction() + " face has a seam between blocks along " + along);
						return;
					}
				}
			}
		}
	}

	private static boolean sameOtherwise(BakedQuad quad, int i, int j, Direction.Axis along) {
		for (Direction.Axis axis : Direction.Axis.values()) {
			if (axis != along && Math.abs(coordinate(quad, i, axis) - coordinate(quad, j, axis)) > CLOSE) return false;
		}
		return true;
	}

	private static float coordinate(BakedQuad quad, int vertex, Direction.Axis axis) {
		var at = quad.position(vertex);
		return switch (axis) {
			case X -> at.x();
			case Y -> at.y();
			case Z -> at.z();
		};
	}

	private static float u(BakedQuad quad, int vertex) {
		return UVPair.unpackU(quad.packedUV(vertex));
	}

	private static float v(BakedQuad quad, int vertex) {
		return UVPair.unpackV(quad.packedUV(vertex));
	}

	private static List<BakedQuad> quads(BlockState state) {
		List<BlockStateModelPart> parts = new ArrayList<>();
		Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(state).collectParts(RandomSource.create(0), parts);
		List<BakedQuad> quads = new ArrayList<>();
		for (BlockStateModelPart part : parts) {
			for (Direction side : Direction.values()) quads.addAll(part.getQuads(side));
			quads.addAll(part.getQuads(null));
		}
		return quads;
	}
}
