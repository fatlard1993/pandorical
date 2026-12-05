package justfatlard.pandorical.gametest;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * A line in the log saying whose tests come next, for a run of many mods' tests in one client.
 *
 * <p>Fabric runs every mod's game tests one after another and stops at the first that fails, and
 * its log names the failure but not which mods had already passed. So the suite's combined test
 * run ({@code mc-test}) puts this at the head of each mod's test list as it packs them: each line it
 * writes means every mod before it finished green, and the last one before a failure names the mod
 * that was running. No mod lists this itself; a run of one mod's tests has nothing to tell apart.
 *
 * <p>It reads the entrypoint Fabric is running, which is Fabric's own field rather than its API, so
 * if that ever moves this says so in the line instead of failing the run: the run then still works,
 * and only loses the mod's name.
 */
public final class Mark implements FabricClientGameTest {
	private static final Logger LOGGER = LoggerFactory.getLogger("pandorical-gametest");

	@Override
	public void runTest(ClientGameTestContext context) {
		LOGGER.info("[mc-test] begin {}", running());
	}

	private static String running() {
		try {
			var container = net.fabricmc.fabric.impl.client.gametest.FabricClientGameTestRunner.currentlyRunningGameTest;
			return container == null ? "?" : container.getProvider().getMetadata().getId();
		} catch (LinkageError e) {
			return "? (" + e + ")";
		}
	}
}
