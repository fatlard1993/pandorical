package justfatlard.pandorical.gametest;

import justfatlard.pandorical.client.render.Culling;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.entity.SignTextSlot;

import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

/**
 * What is left out unseen, each checked from both sides: sign text from behind its board and not
 * from in front, a map from behind its frame and not from in front, a beacon's beam with the
 * camera turned away and not while it looks at the beam, and rain out of view.
 */
public final class CullingUnseen implements FabricClientGameTest {
	private static final int SOUTH = 0, NORTH = 180;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			BlockPos base = server.computeOnServer(s -> connection.getServerPlayer().blockPosition()).above(30);
			server.runCommand("gamemode spectator @a");

			signs(context, server, base);
			maps(context, server, base.east(8));
			beams(context, server, base.west(8));
			weather(context, server, base);
			System.out.println("[pandorical test] PASSED CullingUnseen: left out " + Culling.SIGN_FRONTS + " front and "
				+ Culling.SIGN_BACKS + " back sign texts, " + Culling.FRAMED + " framed maps, " + Culling.BEAM_SECTIONS
				+ " beam sections, " + Culling.WEATHER_COLUMNS + " weather columns");
		}
	}

	private static void signs(ClientGameTestContext context, TestServerContext server, BlockPos sign) {
		server.runOnServer(s -> {
			s.overworld().setBlockAndUpdate(sign, Blocks.OAK_SIGN.defaultBlockState());
			if (s.overworld().getBlockEntity(sign) instanceof SignBlockEntity entity) {
				entity.setText(written("front"), SignTextSlot.FRONT);
				entity.setText(written("back"), SignTextSlot.BACK);
			}
		});
		// A standing sign at rotation 0 has its front text on the north face of its board.
		look(context, server, sign.north(4), SOUTH);
		long[] inFront = during(context, Culling.SIGN_FRONTS, Culling.SIGN_BACKS);
		if (inFront[0] != 0) throw new AssertionError("a sign's front text was left out with the camera in front of it");
		if (inFront[1] == 0) throw new AssertionError("a sign's back text was drawn with the camera in front of it");

		look(context, server, sign.south(4), NORTH);
		long[] behind = during(context, Culling.SIGN_FRONTS, Culling.SIGN_BACKS);
		if (behind[1] != 0) throw new AssertionError("a sign's back text was left out with the camera behind it");
		if (behind[0] == 0) throw new AssertionError("a sign's front text was drawn with the camera behind it");
	}

	private static void maps(ClientGameTestContext context, TestServerContext server, BlockPos wall) {
		server.runOnServer(s -> {
			s.overworld().setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
			ItemFrame frame = new ItemFrame(s.overworld(), wall.south(), Direction.SOUTH);
			frame.setItem(MapItem.create(s.overworld(), wall.getX(), wall.getZ(), (byte) 0, true, false), false);
			s.overworld().addFreshEntity(frame);
		});
		look(context, server, wall.south(4), NORTH);
		if (during(context, Culling.FRAMED)[0] != 0) throw new AssertionError("a map was left out with the camera in front of its frame");
		look(context, server, wall.north(4), SOUTH);
		if (during(context, Culling.FRAMED)[0] == 0) throw new AssertionError("a map was drawn from behind its frame");
	}

	private static void beams(ClientGameTestContext context, TestServerContext server, BlockPos beacon) {
		server.runOnServer(s -> {
			for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
				s.overworld().setBlockAndUpdate(beacon.offset(x, -1, z), Blocks.IRON_BLOCK.defaultBlockState());
			}
			s.overworld().setBlockAndUpdate(beacon, Blocks.BEACON.defaultBlockState());
		});
		// A beacon looks for its pyramid every eighty ticks.
		look(context, server, beacon.south(6), NORTH);
		context.waitTicks(100);
		if (during(context, Culling.BEAM_SECTIONS)[0] != 0) throw new AssertionError("a beacon beam in view was left out");
		look(context, server, beacon.south(6), SOUTH);
		if (during(context, Culling.BEAM_SECTIONS)[0] == 0) throw new AssertionError("a beacon beam behind the camera was drawn");
	}

	private static void weather(ClientGameTestContext context, TestServerContext server, BlockPos at) {
		server.runCommand("fillbiome " + (at.getX() - 24) + " " + (at.getY() - 40) + " " + (at.getZ() - 24) + " "
			+ (at.getX() + 24) + " " + (at.getY() + 20) + " " + (at.getZ() + 24) + " minecraft:plains");
		server.runCommand("weather rain");
		look(context, server, at.south(2), NORTH);
		context.waitTicks(60);
		if (during(context, Culling.WEATHER_COLUMNS)[0] == 0) throw new AssertionError("rain behind the camera was built");
		server.runCommand("weather clear");
	}

	private static SignText written(String line) {
		List<Component> lines = List.of(Component.literal(line), Component.empty(), Component.empty(), Component.empty());
		return new SignText(lines, lines, DyeColor.BLACK, false);
	}

	private static void look(ClientGameTestContext context, TestServerContext server, BlockPos from, int yaw) {
		server.runCommand("tp @a " + (from.getX() + 0.5) + " " + from.getY() + " " + (from.getZ() + 0.5) + " " + yaw + " 0");
		context.waitTicks(10);
	}

	/** How much each count grew over a few frames. */
	private static long[] during(ClientGameTestContext context, AtomicLong... counts) {
		long[] before = new long[counts.length];
		for (int i = 0; i < counts.length; i++) before[i] = counts[i].get();
		context.waitTicks(10);
		long[] grew = new long[counts.length];
		for (int i = 0; i < counts.length; i++) grew[i] = counts[i].get() - before[i];
		return grew;
	}
}
