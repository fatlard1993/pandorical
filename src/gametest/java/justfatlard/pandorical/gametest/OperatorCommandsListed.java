package justfatlard.pandorical.gametest;

import justfatlard.pandorical.settings.ModCommands;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;

/**
 * A command gated by the game's own permission check is listed under the mod that made it, not
 * taken for the game's and left off every page.
 */
public final class OperatorCommandsListed implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, "pandorical");
		String owner = context.computeOnClient(client -> ModCommands.ownerOf("/opprobe"));
		if (!"pandorical-gametest".equals(owner)) {
			throw new AssertionError("/opprobe, gated by Commands.hasPermission, is listed under " + owner
				+ " rather than pandorical-gametest, so its mod's page leaves it off");
		}
		System.out.println("[pandorical test] PASSED OperatorCommandsListed");
	}
}
