package justfatlard.pandorical.gametest;

import java.util.ArrayList;
import java.util.List;
import justfatlard.pandorical.api.PandoricalApi;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

/** A block carved into hundreds of boxes throws no more crumbs, broken, than a full one does; a full one throws what it always has. */
public final class CarvedBlocksCrumble implements FabricClientGameTest {
	private static final int FULL = 64;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		Smoke.run(context, "pandorical", session -> {
			BlockPos[] at = new BlockPos[1];
			session.onServer(server -> {
				at[0] = session.player().blockPosition().offset(2, 3, 0);
				server.overworld().setBlockAndUpdate(at[0], Blocks.STONE.defaultBlockState());
				server.overworld().setBlockAndUpdate(at[0].above(3), Blocks.STONE.defaultBlockState());
				List<AABB> carved = new ArrayList<>();
				for (int x = 0; x < 16; x += 2) for (int y = 0; y < 16; y += 2) for (int z = 0; z < 16; z += 2) {
					if ((x + y + z) / 2 % 2 == 0) carved.add(new AABB(x / 16.0, y / 16.0, z / 16.0, (x + 2) / 16.0, (y + 2) / 16.0, (z + 2) / 16.0));
				}
				PandoricalApi.blockShapes().setShape(server.overworld(), at[0], carved);
			});
			session.waitTicks(20);
			int whole = crumbs(context, at[0].above(3)), carved = crumbs(context, at[0]);
			if (whole != FULL) throw new AssertionError("a full block throws " + whole + " crumbs, not " + FULL);
			if (carved != FULL) throw new AssertionError("a block carved into 256 boxes throws " + carved + " crumbs, not " + FULL);
			System.out.println("[pandorical test] PASSED CarvedBlocksCrumble");
		});
	}

	private static int crumbs(ClientGameTestContext context, BlockPos pos) {
		context.runOnClient(client -> {
			client.particleEngine.clearParticles();
			client.level.addDestroyBlockEffect(pos, Blocks.STONE.defaultBlockState());
		});
		context.waitTicks(1);
		// "SQ 64 T 64": how many of each kind, then how many in all.
		String counted = context.computeOnClient(client -> client.particleEngine.countParticles());
		return Integer.parseInt(counted.substring(counted.lastIndexOf(' ') + 1));
	}
}
