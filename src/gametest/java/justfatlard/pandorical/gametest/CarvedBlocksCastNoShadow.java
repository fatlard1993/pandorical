package justfatlard.pandorical.gametest;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.List;
import justfatlard.pandorical.api.PandoricalApi;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * With smooth lighting on, a block given a shape that is less than whole leaves the floor beside it as
 * bright as open floor; given a whole block's shape, or its own back, it darkens it as any block does.
 * The block itself never changes here, only its shape, so the floor must also be drawn again for that.
 */
public final class CarvedBlocksCastNoShadow implements FabricClientGameTest {
	private static final AABB WHOLE = new AABB(0, 0, 0, 1, 1, 1), POST = new AABB(0.4, 0, 0.4, 0.6, 1, 0.6);
	private static final double NEAR = 2;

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
		BlockPos at = server.computeOnServer(s -> connection.getServerPlayer().blockPosition()).above(8);
		server.runCommand("fill %d %d %d %d %d %d minecraft:white_concrete".formatted(at.getX() - 3, at.getY() - 1, at.getZ() - 3, at.getX() + 3, at.getY() - 1, at.getZ() + 3));
		double open = floor(context, server, connection, at, "open");
		// It takes nothing off the sky's light, as slime does by a level: all that darkens the floor beside it is its shadow.
		server.runOnServer(s -> s.overworld().setBlockAndUpdate(at, BuiltInRegistries.BLOCK.getValue(Identifier.parse(GateContent.CLEAR_ID)).defaultBlockState()));
		double shadowed = floor(context, server, connection, at, "whole");
		if (open - shadowed < 10) throw new AssertionError("a whole block leaves the floor beside it at " + shadowed + " of " + open + ", so nothing here is measured");
		step(context, server, connection, at, "a post", List.of(POST), open);
		step(context, server, connection, at, "a whole block in two halves", List.of(WHOLE.setMaxY(0.5), WHOLE.setMinY(0.5)), shadowed);
		step(context, server, connection, at, "a post again", List.of(POST), open);
		step(context, server, connection, at, "no shape of its own", List.of(), shadowed);
		System.out.println("[pandorical test] PASSED CarvedBlocksCastNoShadow");
	}

	private static void step(ClientGameTestContext context, TestServerContext server, TestServerConnection connection, BlockPos at, String what, List<AABB> boxes, double expected) {
		server.runOnServer(s -> {
			if (boxes.isEmpty()) PandoricalApi.blockShapes().clearShape(s.overworld(), at);
			else PandoricalApi.blockShapes().setShape(s.overworld(), at, boxes);
		});
		double seen = floor(context, server, connection, at, what.replace(' ', '-'));
		System.out.println("SHADOW with %s: %.1f, expected %.1f".formatted(what, seen, expected));
		if (Math.abs(seen - expected) > NEAR) throw new AssertionError("with %s, the floor beside a block is drawn at %.1f, not %.1f".formatted(what, seen, expected));
	}

	/** How bright the middle of the floor block east of it is, from straight above. */
	private static double floor(ClientGameTestContext context, TestServerContext server, TestServerConnection connection, BlockPos at, String name) {
		context.waitTicks(25);
		Vec3 middle = Vec3.atBottomCenterOf(at.east());
		Pictures.look(server, middle.add(0.001, 2 - 1.62, 0), middle);
		try {
			BufferedImage image = javax.imageio.ImageIO.read(Pictures.frame(context, connection, "shadow-" + name).toFile());
			int middleX = image.getWidth() / 2, middleY = image.getHeight() / 2, reach = middleY / 5;
			long total = 0;
			int read = 0;
			for (int x = middleX - reach; x < middleX + reach; x++) for (int y = middleY - reach; y < middleY + reach; y++) {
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
