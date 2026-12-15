package justfatlard.pandorical.gametest;

import justfatlard.pandorical.client.render.LeafCulling;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.renderer.v1.Renderer;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.MutableMesh;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A leaf facing a buried leaf leaves that face out, through the Fabric renderer's quads, the path
 * vanilla's chunk builder and Sodium's both draw from; a leaf facing the canopy's edge keeps it,
 * and with culling off every face is there.
 */
public final class LeavesCulled implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			BlockPos centre = server.computeOnServer(s -> connection.getServerPlayer().blockPosition()).above(20).east(4);
			BlockPos from = centre.offset(-2, -2, -2), to = centre.offset(2, 2, 2);
			server.runCommand("fill " + from.getX() + " " + from.getY() + " " + from.getZ() + " "
				+ to.getX() + " " + to.getY() + " " + to.getZ() + " minecraft:oak_leaves[persistent=true]");
			BlockPos inner = centre.west();
			context.waitFor(client -> client.level.getBlockState(to).getBlock() instanceof LeavesBlock
				&& client.level.getBlockState(from).getBlock() instanceof LeavesBlock);

			int towardsBuriedOff = context.computeOnClient(client -> faces(inner, Direction.EAST));
			if (towardsBuriedOff == 0) throw new AssertionError("an oak leaf drew no east face with culling off");

			context.runOnClient(client -> LeafCulling.setEnforced(true));
			// The world goes on drawing while it switches, as it does when a server asks on joining:
			// a rebuild that drops the renderer's view of the world fails the next frame.
			context.waitTicks(10);
			try {
				int towardsBuried = context.computeOnClient(client -> faces(inner, Direction.EAST));
				if (towardsBuried != 0) {
					throw new AssertionError("a leaf drew " + towardsBuried + " faces towards a buried leaf with culling on");
				}
				int towardsEdge = context.computeOnClient(client -> faces(inner, Direction.WEST));
				if (towardsEdge == 0) {
					throw new AssertionError("a leaf dropped its face towards the canopy's edge, so the shell would show daylight");
				}
			} finally {
				context.runOnClient(client -> LeafCulling.setEnforced(false));
			}
			System.out.println("[pandorical test] PASSED LeavesCulled");
		}
	}

	/** How many quads the block's model emits at {@code pos} facing {@code side}, culled by nothing else. */
	private static int faces(BlockPos pos, Direction side) {
		Minecraft client = Minecraft.getInstance();
		BlockState state = client.level.getBlockState(pos);
		MutableMesh mesh = Renderer.get().mutableMesh();
		client.getModelManager().getBlockStateModelSet().get(state)
			.emitQuads(mesh.emitter(), client.level, pos, state, RandomSource.create(42L), direction -> false);
		int[] count = {0};
		mesh.forEach(quad -> { if (quad.cullFace() == side) count[0]++; });
		return count[0];
	}
}
