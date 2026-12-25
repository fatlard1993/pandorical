package justfatlard.pandorical.gametest;

import justfatlard.pandorical.api.BlockEntry;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.RelPos;
import justfatlard.pandorical.api.StructurePose;
import justfatlard.pandorical.client.structure.StructureManager;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * With smooth lighting on, a block built small out of blocks is drawn as dark as the block itself
 * would be where it stands: on a floor, against a wall put up after it was drawn, and turned. It
 * used to see only its own blocks, and stood a fifth brighter than a real one on a floor and half
 * as bright again beside a wall.
 */
public final class SmallStructureShade implements FabricClientGameTest {
	private static final String ID = "pandorical-gametest:small";
	private static final int CELLS = 8;
	/** Of 255; what was wrong was 18 at the least and 56 at the most. */
	private static final double NEAR = 4;
	private static final Vec3[] SIDES = {new Vec3(0, 0, 1), new Vec3(1, 0, 0), new Vec3(0.001, 1, 0)};

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		System.setProperty("pandorical.test.smoothlighting", "true");
		try {
			context.runOnClient(client -> client.options.ambientOcclusion().set(true));
			try (TestSingleplayerContext world = context.worldBuilder().create()) {
				compare(context, world.getServer(), world.getConnection());
			}
		} finally {
			System.clearProperty("pandorical.test.smoothlighting");
		}
	}

	private static void compare(ClientGameTestContext context, TestServerContext server, TestServerConnection connection) {
		connection.waitForChunksRender();
		server.waitFor(s -> PandoricalApi.isAvailable(connection.getServerPlayer()));
		Pictures.stage(context, server, 6000);
		if (!context.computeOnClient(client -> client.options.ambientOcclusion().get())) throw new AssertionError("smooth lighting is off, so nothing here is measured");
		BlockPos at = server.computeOnServer(s -> connection.getServerPlayer().blockPosition()).above(8);
		server.runCommand("fill %d %d %d %d %d %d minecraft:stone".formatted(at.getX() - 3, at.getY() - 1, at.getZ() - 3, at.getX() + 3, at.getY() - 1, at.getZ() + 3));

		server.runOnServer(s -> s.overworld().setBlockAndUpdate(at, Blocks.CONCRETE.white().defaultBlockState()));
		double[] realOnFloor = faces(context, server, connection, at, "real-floor");
		wall(server, at, "stone");
		double[] realByWall = faces(context, server, connection, at, "real-wall");
		if (realOnFloor[0] - realByWall[0] < 10) throw new AssertionError("a wall does not darken a real block here, so nothing here is measured");

		wall(server, at, "air");
		server.runOnServer(s -> s.overworld().setBlockAndUpdate(at, Blocks.AIR.defaultBlockState()));
		spawn(server, at, 0);
		context.waitFor(client -> StructureManager.byId().get(ID) != null);
		same("on a floor", realOnFloor, faces(context, server, connection, at, "small-floor"));
		wall(server, at, "stone");
		same("with a wall put up beside it", realByWall, faces(context, server, connection, at, "small-wall"));
		spawn(server, at, 90);
		same("turned, beside a wall", turned(realByWall), faces(context, server, connection, at, "small-turned"));
		wall(server, at, "air");
		same("turned, with the wall taken away", turned(realOnFloor), faces(context, server, connection, at, "small-turned-floor"));
	}

	private static void wall(TestServerContext server, BlockPos at, String of) {
		server.runCommand("fill %d %d %d %d %d %d minecraft:%s".formatted(at.getX() - 1, at.getY(), at.getZ() - 1, at.getX() - 1, at.getY() + 2, at.getZ() + 3, of));
	}

	/** A block of white concrete made of white concrete, standing where a real one stood. */
	private static void spawn(TestServerContext server, BlockPos at, int yaw) {
		List<BlockEntry> blocks = new ArrayList<>();
		for (int x = 0; x < CELLS; x++) for (int y = 0; y < CELLS; y++) for (int z = 0; z < CELLS; z++) {
			blocks.add(new BlockEntry(new RelPos(x, y, z), Blocks.CONCRETE.white().defaultBlockState()));
		}
		server.runOnServer(s -> {
			// An empty display, as an invisible armor stand is seen by the spectator taking the pictures.
			Display.BlockDisplay anchor = new Display.BlockDisplay(EntityTypes.BLOCK_DISPLAY, s.overworld());
			anchor.setPos(Vec3.atBottomCenterOf(at));
			s.overworld().addFreshEntity(anchor);
			// It turns about its corner: a quarter turn swings it one block west.
			PandoricalApi.structures().spawn(anchor, ID, blocks, new StructurePose(at.getX() + (yaw == 90 ? 1 : 0), at.getY(), at.getZ(), yaw));
			PandoricalApi.structures().setScale(ID, 1.0F / CELLS);
		});
	}

	/**
	 * A structure's sides keep the light of the way they faced before it turned, as a ship's do under
	 * way: 0.8 looking north or south, 0.6 east or west. Only the shadow the world casts turns.
	 */
	private static double[] turned(double[] real) {
		return new double[] {real[0] * 0.6 / 0.8, real[1] * 0.8 / 0.6, real[2]};
	}

	private static void same(String where, double[] real, double[] small) {
		String[] names = {"front", "side", "top"};
		for (int i = 0; i < real.length; i++) {
			System.out.println("SHADE %s, %s: real %.1f, small %.1f".formatted(where, names[i], real[i], small[i]));
			if (Math.abs(real[i] - small[i]) > NEAR) throw new AssertionError("%s, the %s of a small structure is drawn at %.1f where a real block's is %.1f"
				.formatted(where, names[i], small[i], real[i]));
		}
	}

	private static double[] faces(ClientGameTestContext context, TestServerContext server, TestServerConnection connection, BlockPos at, String name) {
		context.waitTicks(25);
		double[] seen = new double[SIDES.length];
		Vec3 middle = Vec3.atCenterOf(at);
		for (int i = 0; i < SIDES.length; i++) {
			Pictures.look(server, middle.add(SIDES[i].normalize().scale(1.6)).subtract(0, 1.62, 0), middle);
			seen[i] = mean(Pictures.frame(context, connection, "shade-" + name + "-" + i));
		}
		return seen;
	}

	/** The mean of a square in the middle of the picture, inside the face. */
	private static double mean(Path shot) {
		try {
			BufferedImage image = javax.imageio.ImageIO.read(shot.toFile());
			int middleX = image.getWidth() / 2, middleY = image.getHeight() / 2, reach = (int) (middleY * 0.5);
			long total = 0;
			int read = 0;
			for (int x = middleX - reach; x < middleX + reach; x += 2) for (int y = middleY - reach; y < middleY + reach; y += 2) {
				int pixel = image.getRGB(x, y);
				total += ((pixel >> 16) & 0xFF) + ((pixel >> 8) & 0xFF) + (pixel & 0xFF);
				read += 3;
			}
			return (double) total / read;
		} catch (IOException e) {
			throw new AssertionError(e);
		}
	}
}
