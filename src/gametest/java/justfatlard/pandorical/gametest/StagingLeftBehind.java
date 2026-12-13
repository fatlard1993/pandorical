package justfatlard.pandorical.gametest;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

/**
 * A scene staged for a picture is left with its world: the next test's world has the HUD shown and
 * the render distance it had before, whatever a test before it staged.
 */
public final class StagingLeftBehind implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		boolean hiddenBefore = context.computeOnClient(client -> client.gui.hud.isHidden());
		int distanceBefore = context.computeOnClient(client -> client.options.renderDistance().get());
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			world.getConnection().waitForChunksRender();
			Pictures.stage(context, world.getServer(), Pictures.AFTERNOON);
			context.waitTicks(2);
			check(context.computeOnClient(client -> client.gui.hud.isHidden()), "staging did not hide the HUD for the picture");
		}
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			// Not waiting for its chunks to be drawn: a render distance left raised makes that wait outlast the test's.
			context.waitTicks(20);
			boolean hidden = context.computeOnClient(client -> client.gui.hud.isHidden());
			int distance = context.computeOnClient(client -> client.options.renderDistance().get());
			check(hidden == hiddenBefore, "a world after a staged one has the HUD " + (hidden ? "hidden" : "shown") + ", as staging left it");
			check(distance == distanceBefore, "a world after a staged one has render distance " + distance + ", not the " + distanceBefore + " it had before");
		}
		System.out.println("[pandorical test] PASSED StagingLeftBehind");
	}

	private static void check(boolean ok, String why) {
		if (!ok) throw new AssertionError(why);
	}
}
