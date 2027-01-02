package justfatlard.pandorical.gametest;

import justfatlard.pandorical.api.CellsDrawing;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.client.cells.LandCells;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.block.state.BlockState;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

/**
 * A build in the land that is one block's worth of a block looks as that block does in the same
 * place, by the picture: as bright on each side, as shaded in a corner, the same colour from the
 * biome. Once as a single cell, and once as 64 with one texture across them; and one carved to a
 * stair's shape looks as real stairs do, by day and by torchlight. Run with Sodium, and
 * with Iris, it asks the same of them.
 */
public final class BuildsMatchBlocks implements FabricClientGameTest {
	/** The most any part of a colour may be off by, and how many pixels may be off by more: where two cells meet, the odd one takes its colour from the next pixel of the texture. */
	private static final int CLOSE = 3, STRAY = 60;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.waitFor(s -> PandoricalApi.isAvailable(connection.getServerPlayer()));
			server.runCommand("gamemode spectator @a");
			server.runCommand("gamerule advance_time false");
			server.runCommand("time set 6000");
			server.runCommand("weather clear");
			BlockPos at = server.computeOnServer(s -> connection.getServerPlayer().blockPosition()).above(40);
			Block hollow = BuiltInRegistries.BLOCK.getValue(Identifier.parse(GateContent.HOLLOW_ID));
			server.runOnServer(s -> {
				// A floor and two walls, so it stands in a corner's shade.
				for (int x = -6; x <= 6; x++) for (int z = -6; z <= 6; z++) s.overworld().setBlockAndUpdate(at.offset(x, -1, z), Blocks.SMOOTH_STONE.defaultBlockState());
				for (int i = -2; i <= 2; i++) {
					s.overworld().setBlockAndUpdate(at.offset(i, 0, -1), Blocks.SMOOTH_STONE.defaultBlockState());
					s.overworld().setBlockAndUpdate(at.offset(-1, 0, i), Blocks.SMOOTH_STONE.defaultBlockState());
				}
				connection.getServerPlayer().teleportTo(s.overworld(), at.getX() + 2.7, at.getY() + 0.6, at.getZ() + 2.7, Set.of(), 135, 35, true);
			});
			context.waitTicks(60);

			List<String> wrong = new ArrayList<>();
			BufferedImage last = picture(context, "land-nothing");
			for (Block block : List.of(Blocks.SPRUCE_PLANKS, Blocks.GRASS_BLOCK, Blocks.OAK_LEAVES, Blocks.ICE, Blocks.OAK_LOG)) {
				BlockState state = block.defaultBlockState();
				String name = BuiltInRegistries.BLOCK.getKey(block).getPath();
				server.runOnServer(s -> {
					PandoricalApi.blockCells().clearCells(s.overworld(), at);
					s.overworld().setBlockAndUpdate(at, state);
				});
				BufferedImage real = last = drawn(context, connection, at, "land-" + name + "-block", last);
				for (int n : new int[] {1, 4}) {
					// Sixty-four leaves or blocks of ice are not one: they show the faces between them.
					if (n > 1 && !state.isSolidRender()) continue;
					byte[] cells = new byte[n * n * n];
					Arrays.fill(cells, (byte) 1);
					if (n > 1 && block == Blocks.GRASS_BLOCK) continue;
					server.runOnServer(s -> {
						s.overworld().setBlockAndUpdate(at, hollow.defaultBlockState());
						PandoricalApi.blockCells().setCells(s.overworld(), at, List.of(new CellsDrawing(n, n, List.of(state), cells, 0, 0, n)));
					});
					context.waitFor(client -> LandCells.drawnIn(at) == 1);
					String off = "";
					// The chunk is built again off the game's own thread, in its own time.
					for (int tries = 0; tries < 6 && off != null; tries++) {
						context.waitTicks(20);
						connection.waitForChunksRender();
						off = compare(real, picture(context, "land-" + name + "-" + n));
					}
					if (off != null) wrong.add(name + " in " + n * n * n + " cells: " + off);
				}
			}
			// Carved to a stair's shape: its step casts nothing on its tread, by day or by a torch's light.
			BlockState stairs = Blocks.SPRUCE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.WEST);
			for (boolean night : new boolean[] {false, true}) {
				String name = night ? "stairs-night" : "stairs-day";
				server.runOnServer(s -> {
					PandoricalApi.blockCells().clearCells(s.overworld(), at);
					s.overworld().setBlockAndUpdate(at, stairs);
					if (night) s.overworld().setBlockAndUpdate(at.offset(2, 0, 0), Blocks.TORCH.defaultBlockState());
				});
				if (night) server.runCommand("time set 18000");
				BufferedImage real = last = drawn(context, connection, at, "land-" + name + "-block", last);
				server.runOnServer(s -> {
					s.overworld().setBlockAndUpdate(at, hollow.defaultBlockState().setValue(GateContent.CLEAR, true));
					PandoricalApi.blockShapes().setShape(s.overworld(), at, List.of(new AABB(0, 0, 0, 1, 0.5, 1), new AABB(0, 0.5, 0, 0.5, 1, 1)));
					PandoricalApi.blockCells().setCells(s.overworld(), at, List.of(new CellsDrawing(2, 2,
						List.of(Blocks.SPRUCE_PLANKS.defaultBlockState()), new byte[] {1, 1, 1, 1, 1, 0, 1, 0}, 0, 0, 2)));
				});
				context.waitFor(client -> LandCells.drawnIn(at) == 1);
				String off = "";
				for (int tries = 0; tries < 6 && off != null; tries++) {
					context.waitTicks(20);
					connection.waitForChunksRender();
					off = compare(real, picture(context, "land-" + name + "-build"));
				}
				if (off != null) wrong.add(name + ": " + off);
			}
			if (!wrong.isEmpty()) throw new AssertionError("builds in the land do not look like the blocks they are made of:\n  " + String.join("\n  ", wrong));
		}
		System.out.println("[pandorical-test] builds match blocks passed");
	}

	/**
	 * The block itself, once it is what is on the screen: no longer the picture of whatever stood
	 * there before, and the same twice over. A busy machine is seconds late building the chunk again.
	 */
	private static BufferedImage drawn(ClientGameTestContext context, TestServerConnection connection, BlockPos at, String name, BufferedImage before) {
		context.waitFor(client -> LandCells.drawnIn(at) == 0);
		BufferedImage one = picture(context, name);
		for (int tries = 0; tries < 30; tries++) {
			context.waitTicks(20);
			connection.waitForChunksRender();
			BufferedImage two = picture(context, name);
			if (compare(before, two) != null && compare(one, two) == null) return two;
			one = two;
		}
		throw new AssertionError(name + " never came onto the screen");
	}

	private static BufferedImage picture(ClientGameTestContext context, String name) {
		try {
			return ImageIO.read(context.takeScreenshot(name).toFile());
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** What sets the two apart, or null if nothing to speak of does. */
	private static String compare(BufferedImage real, BufferedImage build) {
		int off = 0, most = 0;
		long realSum = 0, buildSum = 0;
		// The block and what is touching it, clear of the messages that come and go lower down.
		for (int y = real.getHeight() * 28 / 100; y < real.getHeight() * 65 / 100; y++) for (int x = real.getWidth() * 34 / 100; x < real.getWidth() * 68 / 100; x++) {
			int a = real.getRGB(x, y), b = build.getRGB(x, y), here = 0;
			for (int shift = 0; shift <= 16; shift += 8) {
				here = Math.max(here, Math.abs((a >> shift & 0xFF) - (b >> shift & 0xFF)));
			}
			most = Math.max(most, here);
			if (here <= CLOSE) continue;
			off++;
			realSum += (a >> 8 & 0xFF);
			buildSum += (b >> 8 & 0xFF);
		}
		if (off <= STRAY) return null;
		return off + " pixels are off, by up to " + most + ": green " + realSum / off + " on the block and " + buildSum / off + " on the build, where they differ";
	}
}
