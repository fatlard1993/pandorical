package justfatlard.pandorical.gametest;

import justfatlard.pandorical.api.BlockEntry;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.RelPos;
import justfatlard.pandorical.api.StructurePose;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * How long a frame takes with a big structure under way in view, and how it looks: a hull of two
 * thousand blocks, planks with glass windows along its sides and glowstone set in its deck, turned
 * and moved every tick while the camera watches. Prints the time per tick over the voyage, and
 * takes it by night, lit by its own lamps, and at the edge of a short view where the fog takes it,
 * into the run folder only. With {@code -Ppictures} only: a measurement and pictures, not a check.
 */
public final class ShipFrames implements FabricClientGameTest {
	private static final String ID = "pandorical-gametest:ship_frames";
	private static final long SEED = 20261021L;
	private static final int LONG = 40, WIDE = 10, HIGH = 5;
	private static final int WARM = 40, VOYAGE = 200;

	private static List<BlockEntry> hull() {
		List<BlockEntry> blocks = new ArrayList<>();
		for (int x = 0; x < LONG; x++) for (int y = 0; y < HIGH; y++) for (int z = 0; z < WIDE; z++) {
			BlockState state = Blocks.OAK_PLANKS.defaultBlockState();
			boolean side = z == 0 || z == WIDE - 1;
			if (side && y == 2 && x % 3 == 1) state = Blocks.GLASS.defaultBlockState();
			if (side && y == 3 && x % 6 == 4) state = Blocks.STAINED_GLASS.red().defaultBlockState();
			if (y == HIGH - 1 && !side && x % 8 == 3 && z % 4 == 1) state = Blocks.GLOWSTONE.defaultBlockState();
			blocks.add(new BlockEntry(new RelPos(x, y, z), state));
		}
		return blocks;
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Pictures.wanted()) return;
		try (TestSingleplayerContext world = Pictures.world(context, SEED)) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			Pictures.stage(context, server, Pictures.MORNING);
			server.waitFor(s -> PandoricalApi.isAvailable(connection.getServerPlayer()));

			BlockPos at = server.computeOnServer(s -> Pictures.ground(s.overworld(), 0, 0)).above(12);
			server.runOnServer(s -> {
				ArmorStand anchor = new ArmorStand(EntityTypes.ARMOR_STAND, s.overworld());
				anchor.setPos(at.getX(), at.getY(), at.getZ());
				anchor.setNoGravity(true);
				anchor.setInvisible(true);
				s.overworld().addFreshEntity(anchor);
				PandoricalApi.structures().spawn(anchor, ID, hull(), new StructurePose(at.getX(), at.getY(), at.getZ(), 0));
			});
			Vec3 eye = Vec3.atCenterOf(at).add(LONG / 2.0, 6, 38);
			Pictures.look(server, eye, Vec3.atCenterOf(at).add(LONG / 2.0, 0, WIDE / 2.0));
			Pictures.settle(context, connection);

			sail(context, server, at, 0, WARM);
			long start = System.nanoTime();
			sail(context, server, at, WARM, VOYAGE);
			double perTick = (System.nanoTime() - start) / 1.0E6 / VOYAGE;
			System.out.printf("[ShipFrames] %d blocks under way: %.2f ms per tick over %d ticks%n", LONG * WIDE * HIGH, perTick, VOYAGE);

			// By night, lit by its own glowstone and seen through its windows.
			server.runCommand("time set 18000");
			take(context, connection, "ship-frames-night");
			// At the edge of a short view, half in the fog.
			server.runCommand("time set " + Pictures.MORNING);
			// Two chunks, raised into open sky and seen from 30 blocks off its side, a little below:
			// the near end clear, the far end in the fog, and no hill in the way.
			BlockPos sky = at.above(30);
			server.runOnServer(s -> PandoricalApi.structures().updatePose(ID, new StructurePose(sky.getX(), sky.getY(), sky.getZ(), 0)));
			context.runOnClient(client -> client.options.renderDistance().set(2));
			Pictures.look(server, Vec3.atCenterOf(sky).add(LONG / 2.0, -6, 30), Vec3.atCenterOf(sky).add(LONG, 0, WIDE / 2.0));
			take(context, connection, "ship-frames-fog");
		}
	}

	/** Turned a little and moved a little each tick, from tick {@code from} to {@code to}. */
	private static void sail(ClientGameTestContext context, TestServerContext server, BlockPos at, int from, int to) {
		for (int tick = from; tick < to; tick++) {
			double x = at.getX() + Math.sin(tick * 0.03) * 3;
			float yaw = (float) (Math.sin(tick * 0.02) * 12);
			server.runOnServer(s -> PandoricalApi.structures().updatePose(ID, new StructurePose(x, at.getY(), at.getZ(), yaw)));
			context.waitTick();
		}
	}

	/** Settled and taken, but left in the run folder: for looking over a change, not for the readme. */
	private static Path take(ClientGameTestContext context, TestServerConnection connection, String name) {
		Pictures.settle(context, connection);
		context.runOnClient(client -> client.gui.hud.getChat().clearMessages(false));
		context.waitTick();
		return context.takeScreenshot(TestScreenshotOptions.of(name).withSize(Pictures.WIDTH, Pictures.HEIGHT).disableCounterPrefix());
	}
}
