package justfatlard.pandorical.gametest;

import justfatlard.pandorical.portal.EndReturn;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EndPortalFrameBlock;
import net.minecraft.world.phys.Vec3;

import java.util.Set;

/** Out of the End beside the End portal the player went in by, where vanilla sends them to their bed. */
public final class EndReturns implements FabricClientGameTest {

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.runCommand("gamemode creative @a");
			server.runOnServer(s -> {
				EndReturn.choose(s, true);
				// Credits on the first way out respawn the player, which is vanilla's trip, not this one.
				connection.getServerPlayer().seenCredits = true;
			});

			BlockPos spawn = server.computeOnServer(s -> connection.getServerPlayer().blockPosition());
			BlockPos middle = spawn.offset(48, 10, 0);
			server.runOnServer(s -> buildEndPortal(s.overworld(), middle));

			travel(context, server, connection, Level.OVERWORLD, middle, Level.END);
			BlockPos exit = new BlockPos(100, 49, 4);
			server.runOnServer(s -> s.getLevel(Level.END).setBlock(exit, Blocks.END_PORTAL.defaultBlockState(), 18));
			Vec3 home = travel(context, server, connection, Level.END, exit, Level.OVERWORLD);

			check(home.distanceTo(Vec3.atBottomCenterOf(middle)) < 4, "the way out of the End came out at " + home + ", not by " + middle);
			boolean inPortal = server.computeOnServer(s ->
				s.overworld().getBlockState(BlockPos.containing(home)).is(Blocks.END_PORTAL));
			check(!inPortal, "the way out of the End came out standing in the End portal, at " + home);
		}
	}

	/** Stand in the portal block at {@code inside} and wait to arrive; where the player arrived. */
	private static Vec3 travel(ClientGameTestContext context, TestServerContext server, TestServerConnection connection,
							   ResourceKey<Level> from, BlockPos inside, ResourceKey<Level> to) {
		context.waitTicks(40);
		server.runOnServer(s -> {
			ServerPlayer player = connection.getServerPlayer();
			ServerLevel level = s.getLevel(from);
			player.setPortalCooldown(0);
			player.teleportTo(level, inside.getX() + 0.5, inside.getY() + 0.5, inside.getZ() + 0.5, Set.of(), 0, 0, true);
		});
		server.waitFor(s -> connection.getServerPlayer().level().dimension() == to, 400);
		context.waitTicks(10);
		return server.computeOnServer(s -> connection.getServerPlayer().position());
	}

	/** A stronghold's portal: a 3 by 3 sheet ringed by filled frames, on a stone floor. */
	private static void buildEndPortal(ServerLevel level, BlockPos middle) {
		for (BlockPos pos : BlockPos.betweenClosed(middle.offset(-4, -1, -4), middle.offset(4, -1, 4))) {
			level.setBlock(pos, Blocks.STONE.defaultBlockState(), 18);
		}
		for (int x = -2; x <= 2; x++) {
			for (int z = -2; z <= 2; z++) {
				BlockPos pos = middle.offset(x, 0, z);
				boolean ring = Math.abs(x) == 2 || Math.abs(z) == 2;
				boolean corner = Math.abs(x) == 2 && Math.abs(z) == 2;
				if (corner) continue;
				if (!ring) {
					level.setBlock(pos, Blocks.END_PORTAL.defaultBlockState(), 18);
					continue;
				}
				Direction facing = x == -2 ? Direction.EAST : x == 2 ? Direction.WEST : z == -2 ? Direction.SOUTH : Direction.NORTH;
				level.setBlock(pos, Blocks.END_PORTAL_FRAME.defaultBlockState()
					.setValue(EndPortalFrameBlock.FACING, facing).setValue(EndPortalFrameBlock.HAS_EYE, true), 18);
			}
		}
	}

	private static void check(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}
}
