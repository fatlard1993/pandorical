package justfatlard.pandorical.gametest;

import justfatlard.pandorical.api.BlockEntry;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.RelPos;
import justfatlard.pandorical.api.StructurePose;
import justfatlard.pandorical.client.structure.StructureManager;
import justfatlard.pandorical.client.structure.StructureMesh;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * A block built small out of thousands is asked for its light once for each cell of the world it
 * stands in, not once for each of its blocks, and still notices a light come up on any side of it,
 * with a lamp of its own aboard or none.
 */
public final class SmallStructureLight implements FabricClientGameTest {
	private static final String ID = "pandorical-gametest:small-light";
	private static final int CELLS = 16;
	/** The cell it stands in and those round it. */
	private static final int CELLS_ROUND = 27;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.waitFor(s -> PandoricalApi.isAvailable(connection.getServerPlayer()));
			Pictures.stage(context, server, 6000);
			BlockPos at = server.computeOnServer(s -> connection.getServerPlayer().blockPosition()).above(8);
			Vec3 middle = Vec3.atCenterOf(at);
			Pictures.look(server, middle.add(0, -1.62, 4), middle);
			for (boolean lamp : new boolean[] {false, true}) {
				spawn(server, at, lamp);
				context.waitTicks(30);
				context.waitFor(client -> mesh() != null);
				int reads = context.computeOnClient(client -> mesh().lightReads());
				System.out.println("SHADE light reads %d, lamp %s".formatted(reads, lamp));
				if (!lamp && reads > CELLS_ROUND) throw new AssertionError("a small structure standing still is asked for its light at " + reads + " places, not " + CELLS_ROUND + " or fewer");
				if (lamp && reads >= CELLS * CELLS * 5) throw new AssertionError("with a lamp aboard its light is read at " + reads + " places, nearly one for each block");
				for (Direction side : Direction.values()) {
					StructureMesh before = context.computeOnClient(client -> mesh());
					// Without a lamp, just enough to change the one cell beside it; the lamp's own light hides any so dim.
					BlockPos from = at.relative(side, 2);
					int level = lamp ? 15 : 3;
					server.runOnServer(s -> s.overworld().setBlockAndUpdate(from, Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, level)));
					waitForAnother(context, before, "a light coming up " + side + " of it, lamp aboard " + lamp);
					context.waitTicks(30);
					StructureMesh lit = context.computeOnClient(client -> mesh());
					server.runOnServer(s -> s.overworld().setBlockAndUpdate(from, Blocks.AIR.defaultBlockState()));
					waitForAnother(context, lit, "a light going out " + side + " of it, lamp aboard " + lamp);
					context.waitTicks(30);
				}
			}
		}
	}

	private static void waitForAnother(ClientGameTestContext context, StructureMesh before, String what) {
		for (int tick = 0; tick < 60; tick++) {
			if (context.computeOnClient(client -> mesh() != null && mesh() != before)) return;
			context.waitTick();
		}
		throw new AssertionError(what + " was not noticed");
	}

	private static StructureMesh mesh() {
		var structure = StructureManager.byId().get(ID);
		return structure == null ? null : structure.mesh();
	}

	private static void spawn(TestServerContext server, BlockPos at, boolean lamp) {
		List<BlockEntry> blocks = new ArrayList<>();
		for (int x = 0; x < CELLS; x++) for (int y = 0; y < CELLS; y++) for (int z = 0; z < CELLS; z++) {
			boolean glows = lamp && x == 8 && y == CELLS - 1 && z == 8;
			blocks.add(new BlockEntry(new RelPos(x, y, z), glows ? Blocks.SOUL_LANTERN.defaultBlockState() : Blocks.CONCRETE.white().defaultBlockState()));
		}
		server.runOnServer(s -> {
			Display.BlockDisplay anchor = new Display.BlockDisplay(EntityTypes.BLOCK_DISPLAY, s.overworld());
			anchor.setPos(Vec3.atBottomCenterOf(at));
			s.overworld().addFreshEntity(anchor);
			PandoricalApi.structures().spawn(anchor, ID, blocks, new StructurePose(at.getX(), at.getY(), at.getZ(), 0));
			PandoricalApi.structures().setScale(ID, 1.0F / CELLS);
		});
	}
}
