package justfatlard.pandorical.gametest;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.imageio.ImageIO;

import justfatlard.pandorical.api.PandoricalApi;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * A block display is shaded as a placed block is: each face by the way it points in the world, up
 * full, north and south a little darker, east and west darker again. The game drew a display lit as a
 * held item is, which left its sides darker than a placed block's, so a felled tree's trunk went dark
 * as it began to fall and bright again as it landed.
 *
 * <p>One block of white concrete hangs in open sky at noon, its texture the same on every face, so a
 * face's brightness on screen is its shade and nothing else. It is shot from the east, the south and
 * above as a placed block; then as a block display in the same place; then as a display spun a
 * quarter turn about the east-west axis, which puts faces that were not facing those ways in front of
 * the camera; and last as a display spun an eighth of a turn, its old top facing up and south at once,
 * which should be shaded between the placed block's top and its south side.
 *
 * <p>Then a ladder on black concrete, shot from the south placed and as a display: a ladder's model
 * fixes the direction it is shaded as (up, which is how a model says "shade": false now), so placed
 * it is shaded full whichever way it faces, and so should its display be. Fabric's renderer, which
 * draws every block display when it is present, writes a model a vertex at a time and does not say
 * so on its own.
 */
public final class BlockDisplaysShadedAsPlaced implements FabricClientGameTest {
	/** How far a display's face may stray from the placed block's, as a share of it. */
	private static final double TOLERANCE = 0.04;
	/** Half the side of the square read in the middle of the frame, in pixels. */
	private static final int PATCH = 90;
	private static final double NOON = 6000;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.waitFor(s -> PandoricalApi.isAvailable(connection.getServerPlayer()));
			Pictures.stage(context, server, (int) NOON);
			BlockPos at = server.computeOnServer(s -> connection.getServerPlayer().blockPosition()).above(8);
			Vec3 centre = Vec3.atCenterOf(at);
			Map<String, Vec3> views = new LinkedHashMap<>();
			views.put("east", new Vec3(1, 0, 0));
			views.put("south", new Vec3(0, 0, 1));
			views.put("top", new Vec3(0.001, 1, 0));

			server.runCommand("setblock %d %d %d minecraft:white_concrete".formatted(at.getX(), at.getY(), at.getZ()));
			Map<String, Double> placed = shoot(context, server, connection, centre, views, "placed");
			server.runCommand("setblock %d %d %d minecraft:air".formatted(at.getX(), at.getY(), at.getZ()));

			int id = display(context, server, at, 0F);
			Map<String, Double> display = shoot(context, server, connection, centre, views, "display");
			remove(server, id);

			id = display(context, server, at, 90F);
			Map<String, Double> quarter = shoot(context, server, connection, centre, views, "display-quarter-turn");
			remove(server, id);

			id = display(context, server, at, 45F);
			// Looking straight at the old top, which now faces up and to the south.
			Map<String, Double> eighth = shoot(context, server, connection, centre, Map.of("up-south", new Vec3(0, 1, 1)), "display-eighth-turn");
			remove(server, id);

			// A ladder against black concrete, so the ladder is most of what the middle of the frame shows.
			Map<String, Vec3> south = Map.of("south", new Vec3(0, 0, 1));
			BlockPos wall = at.north();
			server.runCommand("setblock %d %d %d minecraft:black_concrete".formatted(wall.getX(), wall.getY(), wall.getZ()));
			server.runCommand("setblock %d %d %d minecraft:ladder[facing=south]".formatted(at.getX(), at.getY(), at.getZ()));
			double ladderPlaced = shoot(context, server, connection, centre, south, "ladder-placed").get("south");
			server.runCommand("setblock %d %d %d minecraft:air".formatted(at.getX(), at.getY(), at.getZ()));
			id = display(context, server, at, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.SOUTH), 0F);
			double ladderDisplay = shoot(context, server, connection, centre, south, "ladder-display").get("south");
			remove(server, id);
			server.runCommand("setblock %d %d %d minecraft:air".formatted(wall.getX(), wall.getY(), wall.getZ()));

			List<String> off = new ArrayList<>();
			StringBuilder seen = new StringBuilder();
			for (String view : views.keySet()) {
				double want = placed.get(view);
				seen.append("\n  ").append(view).append(": placed %.1f, display %.1f, quarter turn %.1f"
					.formatted(want, display.get(view), quarter.get(view)));
				near(off, "a display's " + view + " face", display.get(view), want);
				near(off, "a quarter-turned display's " + view + " face", quarter.get(view), want);
			}
			// Shade is linear in the light, so a face halfway between up and south is shaded halfway between.
			double between = (placed.get("top") + placed.get("south")) / 2;
			seen.append("\n  up-south: eighth turn %.1f, between the placed top and south %.1f".formatted(eighth.get("up-south"), between));
			near(off, "an eighth-turned display's face pointing up and south", eighth.get("up-south"), between);
			seen.append("\n  ladder from the south: placed %.1f, display %.1f".formatted(ladderPlaced, ladderDisplay));
			near(off, "a ladder display, whose model fixes its shade,", ladderDisplay, ladderPlaced);
			System.out.println("[pandorical test] BlockDisplaysShadedAsPlaced brightness:" + seen);
			if (!off.isEmpty()) throw new AssertionError("block displays are not shaded as placed blocks are:\n  "
				+ String.join("\n  ", off) + "\nbrightness seen:" + seen);
		}
		System.out.println("[pandorical test] PASSED BlockDisplaysShadedAsPlaced");
	}

	private static void near(List<String> off, String what, double seen, double want) {
		if (Math.abs(seen - want) > want * TOLERANCE) off.add("%s is %.1f, where a placed block's is %.1f".formatted(what, seen, want));
	}

	/** A white concrete display filling the block at {@code at}, spun about its middle round the east-west axis. */
	private static int display(ClientGameTestContext context, TestServerContext server, BlockPos at, float degrees) {
		return display(context, server, at, Blocks.CONCRETE.white().defaultBlockState(), degrees);
	}

	private static int display(ClientGameTestContext context, TestServerContext server, BlockPos at, BlockState block, float degrees) {
		int id = server.computeOnServer(s -> {
			Display.BlockDisplay display = new Display.BlockDisplay(EntityTypes.BLOCK_DISPLAY, s.overworld());
			display.setPos(at.getX(), at.getY(), at.getZ());
			display.setBlockState(block);
			s.overworld().addFreshEntity(display);
			if (degrees != 0F) PandoricalApi.displaySpins().spin(display, new Vector3f(0.5F), new Vector3f(1, 0, 0), degrees, 1);
			return display.getId();
		});
		context.waitFor(client -> client.level.getEntity(id) instanceof Display.BlockDisplay);
		context.waitTicks(5);
		return id;
	}

	private static void remove(TestServerContext server, int id) {
		server.runOnServer(s -> {
			var entity = s.overworld().getEntity(id);
			if (entity != null) entity.discard();
		});
	}

	/** The mean brightness of the middle of the frame, looking at the block's centre from each side named. */
	private static Map<String, Double> shoot(ClientGameTestContext context, TestServerContext server, TestServerConnection connection,
			Vec3 centre, Map<String, Vec3> views, String what) {
		Map<String, Double> out = new LinkedHashMap<>();
		for (Map.Entry<String, Vec3> view : views.entrySet()) {
			Vec3 eye = centre.add(view.getValue().normalize().scale(1.6));
			// The camera's eye stands 1.62 above the position it is put at.
			Pictures.look(server, eye.subtract(0, 1.62, 0), centre);
			Path shot = Pictures.frame(context, connection, "block-display-shade-" + what + "-" + view.getKey());
			out.put(view.getKey(), brightness(shot));
		}
		return out;
	}

	private static double brightness(Path shot) {
		try {
			BufferedImage image = ImageIO.read(shot.toFile());
			int cx = image.getWidth() / 2, cy = image.getHeight() / 2;
			long total = 0;
			int count = 0;
			for (int x = cx - PATCH; x < cx + PATCH; x += 2) {
				for (int y = cy - PATCH; y < cy + PATCH; y += 2) {
					int p = image.getRGB(x, y);
					total += ((p >> 16) & 0xFF) + ((p >> 8) & 0xFF) + (p & 0xFF);
					count += 3;
				}
			}
			return (double) total / count;
		} catch (IOException e) {
			throw new AssertionError("could not read " + shot, e);
		}
	}
}
