package justfatlard.pandorical.gametest;

import java.util.Set;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Arriving in another level, a player no longer stands on the block they left, which is somewhere unmade there. */
public final class ArrivalLeavesNoFootprint implements FabricClientGameTest {
	private static final double AWAY = 3000.5, OVER_THE_ROOF = 130;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;

		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			world.getConnection().waitForChunksRender();
			context.waitTicks(20);
			BlockPos[] left = new BlockPos[1];
			String[] said = new String[1];
			world.getServer().runOnServer(server -> {
				ServerPlayer player = world.getConnection().getServerPlayer();
				check(player.mainSupportingBlockPos.isPresent(), "the player is not standing, so this shows nothing");
				left[0] = player.getOnPos();
				ServerLevel nether = server.getLevel(Level.NETHER);
				check(made(nether, left[0]) == null, "the place is there already, so this shows nothing");
				Vec3 home = player.position();
				player.teleportTo(nether, AWAY, OVER_THE_ROOF, AWAY, Set.of(), 0, 0, true);
				check(player.level() == nether, "the player did not go");
				BlockPos on = player.getOnPos();
				if (on.distManhattan(player.blockPosition()) > 3) said[0] = "arrived at " + player.blockPosition() + ", standing on " + on;
				check(home.distanceTo(player.position()) > 1000, "the player went nowhere");
			});
			context.waitTicks(10);
			world.getServer().runOnServer(server -> {
				if (made(server.getLevel(Level.NETHER), left[0]) != null) said[0] = (said[0] == null ? "" : said[0] + "; ") + "the place left behind was made in the new level";
			});
			check(said[0] == null, said[0]);
			// The same within a level.
			world.getServer().runOnServer(server -> {
				ServerPlayer player = world.getConnection().getServerPlayer();
				player.mainSupportingBlockPos = java.util.Optional.of(player.blockPosition().offset(500, 0, 0));
				player.teleportTo(player.getX() + 8, player.getY() + 2, player.getZ());
				check(player.getOnPos().distManhattan(player.blockPosition()) <= 3, "moved within a level, still standing on " + player.getOnPos());
			});
			// Forgotten, not lost: the floor they come down on is named again, and nothing else is.
			BlockPos[] floor = new BlockPos[1];
			world.getServer().runOnServer(server -> {
				ServerPlayer player = world.getConnection().getServerPlayer();
				floor[0] = player.blockPosition().offset(6, 0, 0);
				for (BlockPos at : BlockPos.betweenClosed(floor[0].offset(-2, 0, -2), floor[0].offset(2, 0, 2))) player.level().setBlockAndUpdate(at, Blocks.STONE.defaultBlockState());
				player.fallDistance = 0;
				player.teleportTo(floor[0].getX() + 0.5, floor[0].getY() + 1, floor[0].getZ() + 0.5);
			});
			context.waitTicks(40);
			world.getServer().runOnServer(server -> {
				ServerPlayer player = world.getConnection().getServerPlayer();
				check(player.onGround() && player.mainSupportingBlockPos.isPresent() && player.getOnPos().equals(floor[0]),
					"came down on " + floor[0] + ", standing on " + player.getOnPos() + ", named " + player.mainSupportingBlockPos);
			});
		}
		System.out.println("[pandorical test] PASSED ArrivalLeavesNoFootprint");
	}

	private static Object made(ServerLevel level, BlockPos at) {
		return level.getChunkSource().getChunkNow(at.getX() >> 4, at.getZ() >> 4);
	}

	private static void check(boolean ok, String complaint) {
		if (!ok) throw new AssertionError(complaint);
	}
}
