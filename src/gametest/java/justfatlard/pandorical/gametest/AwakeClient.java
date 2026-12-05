package justfatlard.pandorical.gametest;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.InactivityFpsLimit;

/**
 * A test client never counts itself AFK: nothing types under xvfb, and a client that did would cap
 * itself at 10 frames a second ten minutes in, which is 10 ticks a second for every test after.
 */
public final class AwakeClient implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		InactivityFpsLimit limit = context.computeOnClient(client -> client.options.inactivityFpsLimit().get());
		if (limit != InactivityFpsLimit.MINIMIZED) {
			throw new AssertionError("a test client throttles itself when idle: inactivityFpsLimit is " + limit);
		}
	}
}
