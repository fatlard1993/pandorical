package justfatlard.pandorical.gametest;

import justfatlard.pandorical.api.PandoricalApi;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.renderer.entity.state.BlockDisplayEntityRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * A block display is coloured as its block is standing where the display stands: oak leaves and
 * grass in a swamp take the swamp's colour, not the plain default the game gives a block that stands
 * nowhere; birch leaves keep their own fixed colour, and cherry leaves stay untinted. A tree felled
 * as block displays fell in the default green and turned the biome's colour only as it landed.
 */
public final class BlockDisplaysTintedInWorld implements FabricClientGameTest {
	private static final List<Block> BLOCKS = List.of(Blocks.OAK_LEAVES, Blocks.GRASS_BLOCK, Blocks.BIRCH_LEAVES, Blocks.CHERRY_LEAVES);

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.waitFor(s -> PandoricalApi.isAvailable(connection.getServerPlayer()));
			BlockPos at = server.computeOnServer(s -> connection.getServerPlayer().blockPosition()).offset(6, 2, 0);
			// Swamp well past every display, so the blended colour is the swamp's alone.
			server.runCommand("fillbiome %d %d %d %d %d %d minecraft:swamp".formatted(at.getX() - 12, at.getY() - 4,
				at.getZ() - 12, at.getX() + 12, at.getY() + 4, at.getZ() + 12));
			List<Integer> ids = server.computeOnServer(s -> {
				List<Integer> made = new ArrayList<>();
				for (int i = 0; i < BLOCKS.size(); i++) {
					Display.BlockDisplay display = new Display.BlockDisplay(EntityTypes.BLOCK_DISPLAY, s.overworld());
					display.setPos(at.getX(), at.getY(), at.getZ() + 2 * i);
					display.setBlockState(BLOCKS.get(i).defaultBlockState());
					s.overworld().addFreshEntity(display);
					made.add(display.getId());
				}
				return made;
			});
			context.waitFor(client -> ids.stream().allMatch(id -> client.level.getEntity(id) instanceof Display.BlockDisplay));
			context.waitTicks(5);

			String wrong = context.computeOnClient(client -> {
				StringBuilder off = new StringBuilder();
				for (int id : ids) {
					Display.BlockDisplay display = (Display.BlockDisplay) client.level.getEntity(id);
					BlockState state = display.blockRenderState().blockState();
					int[] drawn = drawnTints(client, display);
					int[] standing = standingTints(client, state, display.blockPosition());
					if (!Arrays.equals(drawn, standing)) off.append("\n  ").append(state).append(" is drawn tinted ")
						.append(hex(drawn)).append(", where standing it is ").append(hex(standing));
					if (state.is(Blocks.CHERRY_LEAVES) && drawn.length != 0) off.append("\n  cherry leaves are tinted ").append(hex(drawn));
				}
				BlockState oak = Blocks.OAK_LEAVES.defaultBlockState();
				int plain = client.getBlockColors().getTintSource(oak, 0).color(oak);
				if (standingTints(client, oak, at)[0] == plain) off.append("\n  the swamp did not take: oak leaves there are the plain ").append(hex(plain));
				return off.isEmpty() ? null : off.toString();
			});
			check(wrong == null, "block displays in a swamp are not coloured as their blocks are there:" + wrong);
		}
	}

	/** The tints the game resolves to draw this display's block, as its renderer extracts them for a frame. */
	private static int[] drawnTints(Minecraft client, Display.BlockDisplay display) {
		var state = (BlockDisplayEntityRenderState) client.getEntityRenderDispatcher().extractEntity(display, 1F);
		return state.blockModel.tintLayers().toIntArray();
	}

	/** The tints the world draws this block with, standing at this place. */
	private static int[] standingTints(Minecraft client, BlockState state, BlockPos pos) {
		List<BlockTintSource> sources = client.getBlockColors().getTintSources(state);
		int[] tints = new int[sources.size()];
		for (int i = 0; i < tints.length; i++) tints[i] = sources.get(i).colorInWorld(state, client.level, pos);
		return tints;
	}

	private static String hex(int colour) {
		return "#%06X".formatted(colour & 0xFFFFFF);
	}

	private static String hex(int[] colours) {
		List<String> out = new ArrayList<>();
		for (int colour : colours) out.add(hex(colour));
		return out.toString();
	}

	private static void check(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}
}
