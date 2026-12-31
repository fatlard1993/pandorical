package justfatlard.pandorical.gametest;

import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.PortalApi;
import justfatlard.pandorical.client.portal.PortalViews;
import justfatlard.pandorical.portal.FarSides;
import justfatlard.pandorical.portal.ImmersivePortals;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.NetherPortalBlock;
import net.minecraft.world.phys.Vec3;

/** Standing by a portal whose far side was never made does not make the server stop and make it; once it is made, it shows. */
public final class FarSideWaitsForNoLand implements FabricClientGameTest {
	private static final int UNMADE = 100_000;
	private static volatile BlockPos farPortal;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		farPortal = null;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			world.getConnection().waitForChunksRender();
			PandoricalApi.portals().lookThrough((viewer, level, pos) -> farPortal != null && level.dimension() == Level.OVERWORLD
				? PortalApi.FarEnd.of(GlobalPos.of(Level.NETHER, farPortal)) : null);
			Vec3 middle = server.computeOnServer(s -> {
				ImmersivePortals.choose(s, true);
				ServerLevel level = s.overworld();
				BlockPos at = world.getConnection().getServerPlayer().blockPosition().above(20);
				portal(level, at);
				world.getConnection().getServerPlayer().setNoGravity(true);
				world.getConnection().getServerPlayer().teleportTo(at.getX() + 0.5, at.getY(), at.getZ() - 4);

				ServerLevel nether = s.getLevel(Level.NETHER);
				BlockPos nowhere = new BlockPos(UNMADE + 8, 64, 8);
				ask(nether, nowhere, nowhere);
				farPortal = nowhere;
				FarSides.pass(s);
				if (ready(nether, nowhere)) throw new AssertionError("looking through a portal stopped the server to make its far side");

				// The portal's own land made, what lies beside it not.
				BlockPos edge = new BlockPos(2 * UNMADE + 8, 64, 8);
				nether.getChunk(edge);
				portal(nether, edge);
				BlockPos beside = edge.offset(16, 0, 0);
				ask(nether, edge, beside);
				farPortal = edge;
				FarSides.pass(s);
				if (ready(nether, beside)) throw new AssertionError("looking through a portal stopped the server to make the land beside its far side");
				return Vec3.atBottomCenterOf(at);
			});
			context.waitFor(client -> !PortalViews.shownFrom(middle.add(0, 1, -4)).isEmpty(), 1200);
			farPortal = null;
		}
		System.out.println("[pandorical test] PASSED FarSideWaitsForNoLand");
	}

	/** A sheet two wide and three high; nothing is asked to look at its neighbours, which would make their land. */
	private static void portal(ServerLevel level, BlockPos corner) {
		for (int up = 0; up < 3; up++) for (int along = 0; along < 2; along++) {
			level.setBlock(corner.offset(along, up, 0), Blocks.NETHER_PORTAL.defaultBlockState().setValue(NetherPortalBlock.AXIS, Direction.Axis.X),
				Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		}
	}

	private static void ask(ServerLevel level, BlockPos around, BlockPos unmade) {
		level.getChunkSource().addTicketWithRadius(TicketType.PORTAL, ChunkPos.containing(around), 2);
		level.getChunkSource().tick(() -> false, false);
		if (!level.isLoaded(unmade)) throw new AssertionError("the land at " + unmade + " was not asked for, so this shows nothing");
		if (ready(level, unmade)) throw new AssertionError("the land at " + unmade + " is made already, so this shows nothing");
	}

	private static boolean ready(ServerLevel level, BlockPos pos) {
		return level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null;
	}
}
