package justfatlard.pandorical.gametest;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.util.List;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.client.content.StandInSky;
import justfatlard.pandorical.protocol.BlockSkyConfigS2C;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;

/**
 * Daylight inside a stand-in is what it is inside the block it stands in for. A whole outline takes
 * a level off it, which draws every face set in from the block's edge a tenth too dark, so the
 * server names the blocks that let the sky through all the same, and only those.
 */
public final class StandInsLetTheSkyIn implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, "pandorical", session -> {
			List<String> named = PandoricalApi.contentRegistry().skyThrough();
			check(named.contains(GateContent.CLEAR_ID), "the server does not name a whole block the sky comes through: " + named);
			check(!named.contains(GateContent.BLOCK_ID), "the server names a block the sky does not come through");

			ByteBuf buf = Unpooled.buffer();
			BlockSkyConfigS2C.STREAM_CODEC.encode(buf, new BlockSkyConfigS2C(named));
			BlockSkyConfigS2C read = BlockSkyConfigS2C.STREAM_CODEC.decode(buf);
			check(!buf.isReadable() && read.blocks().equals(named), "the list changed on the wire: " + read.blocks());

			try {
				StandInSky.forget();
				StandInSky.apply(GateContent.CLEAR_ID, StandInContent.standIn);
				check(within(context, session) == 14, "a stand-in nothing was said of should go by its outline, and has light " + within(context, session));
				StandInSky.receive(read);
				StandInSky.apply(GateContent.CLEAR_ID, StandInContent.standIn);
				check(within(context, session) == 15, "daylight inside the stand-in is " + within(context, session) + ", not the 15 inside the real block");
				// Kept by the client for a server that says otherwise.
				StandInSky.receive(new BlockSkyConfigS2C(List.of()));
				StandInSky.apply(GateContent.CLEAR_ID, StandInContent.standIn);
				check(within(context, session) == 14, "a stand-in kept what an earlier server said");
			} finally {
				StandInSky.forget();
				StandInSky.apply(GateContent.CLEAR_ID, StandInContent.standIn);
			}
			System.out.println("[pandorical-test] stand-ins let the sky in passed");
		});
	}

	/** The sky's light the client has inside a stand-in put down afresh in the open. */
	private static int within(ClientGameTestContext context, Smoke.Session session) {
		BlockPos[] put = new BlockPos[1];
		session.onServer(server -> {
			put[0] = session.player().blockPosition().offset(3, 2, 0);
		});
		BlockPos at = put[0];
		session.onServer(server -> server.overworld().setBlockAndUpdate(at, StandInContent.standIn.defaultBlockState()));
		context.waitTicks(20);
		int light = context.computeOnClient(client -> client.level.getBrightness(LightLayer.SKY, at));
		// Gone before its answer is changed: light is worked out again only where a block gives way to one that takes a different share of it.
		session.onServer(server -> server.overworld().setBlockAndUpdate(at, Blocks.AIR.defaultBlockState()));
		context.waitTicks(10);
		return light;
	}

	private static void check(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}
}
