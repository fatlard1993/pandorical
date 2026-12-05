package justfatlard.pandorical.gametest;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.InactivityFpsLimit;

/**
 * A test client never counts itself AFK: nothing types under xvfb, and a client that did would cap
 * itself at 10 frames a second ten minutes in, which is 10 ticks a second for every test after. It
 * runs after the start of every test, where Fabric has just put the launch options back.
 */
public final class AwakeClient implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		// A tick in: Fabric puts every option back to its launch value as each test begins, and the
		// setting is made again on the next tick.
		context.waitTick();
		InactivityFpsLimit limit = context.computeOnClient(client -> client.options.inactivityFpsLimit().get());
		if (limit != InactivityFpsLimit.MINIMIZED) {
			throw new AssertionError("a test client throttles itself when idle: inactivityFpsLimit is " + limit);
		}
	}
}
