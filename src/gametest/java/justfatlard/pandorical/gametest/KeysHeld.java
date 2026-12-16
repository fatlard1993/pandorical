package justfatlard.pandorical.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import justfatlard.pandorical.api.ComponentBuilder;
import justfatlard.pandorical.api.ComponentType;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.ScreenBuilder;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * A screen played with the keys: what the client reports as held follows the keys going down and
 * up (WASD and the arrows naming the same directions, in a fixed order), E held as use does not
 * close the screen, and closing it reports an empty set so the server never keeps a key held. A
 * pad's hold, fed through HeldInput, is reported as a key's is.
 */
public final class KeysHeld implements FabricClientGameTest {
	private static final String TYPE = "pandorical-gametest:keys_held";

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		List<String> reports = new CopyOnWriteArrayList<>();
		PandoricalApi.screens().onAction(TYPE, "keys", (player, data) -> reports.add(data.getOrDefault(ComponentType.KEYS_HELD, "?")));
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			world.getServer().runOnServer(s -> PandoricalApi.screens().open(connection.getServerPlayer(), new ScreenBuilder(TYPE)
				.size(40, 20).panel("frame", 0, 0, 40, 20, java.util.Map.of())
				.component(new ComponentBuilder("keys", ComponentType.KEYS))
				.build()));
			context.waitTicks(10);

			context.getInput().holdKey(InputConstants.KEY_W);
			context.waitTicks(5);
			expect(reports, "up", "holding W");
			context.getInput().holdKey(InputConstants.KEY_RIGHT);
			context.waitTicks(5);
			expect(reports, "up,right", "holding W and the right arrow");
			context.getInput().releaseKey(InputConstants.KEY_W);
			context.waitTicks(5);
			expect(reports, "right", "letting W go");
			context.getInput().releaseKey(InputConstants.KEY_RIGHT);
			context.getInput().holdKey(InputConstants.KEY_E);
			context.waitTicks(5);
			expect(reports, "use", "holding E");
			if (context.computeOnClient(client -> client.gui.screen()) == null) throw new AssertionError("E held as use closed the screen");
			context.getInput().releaseKey(InputConstants.KEY_E);
			context.waitTicks(5);
			expect(reports, "", "letting every key go");

			// A pad's hold arrives through HeldInput, not as a key, and the screen says it wants one.
			if (!context.computeOnClient(client -> justfatlard.pandorical.client.screen.HeldInput.wanted())) throw new AssertionError("a keys screen did not say it reads held input");
			context.runOnClient(client -> justfatlard.pandorical.client.screen.HeldInput.feed("gametest", java.util.EnumSet.of(justfatlard.pandorical.client.screen.HeldInput.Hold.LEFT)));
			context.waitTicks(5);
			expect(reports, "left", "a pad holding left");
			context.runOnClient(client -> justfatlard.pandorical.client.screen.HeldInput.feed("gametest", java.util.EnumSet.noneOf(justfatlard.pandorical.client.screen.HeldInput.Hold.class)));
			context.waitTicks(5);
			expect(reports, "", "the pad letting go");

			// Closed with a key still down: the server is told nothing is held.
			context.getInput().holdKey(InputConstants.KEY_S);
			context.waitTicks(5);
			expect(reports, "down", "holding S");
			context.getInput().pressKey(InputConstants.KEY_ESCAPE);
			context.waitTicks(5);
			context.getInput().releaseKey(InputConstants.KEY_S);
			if (context.computeOnClient(client -> client.gui.screen()) != null) throw new AssertionError("Escape did not close a keys screen");
			if (context.computeOnClient(client -> justfatlard.pandorical.client.screen.HeldInput.wanted())) throw new AssertionError("a closed keys screen still says it reads held input");
			expect(reports, "", "closing the screen with S still held");

			// No report repeats: each is a change.
			List<String> seen = new ArrayList<>(reports);
			for (int i = 1; i < seen.size(); i++) {
				if (seen.get(i).equals(seen.get(i - 1))) throw new AssertionError("the same keys were reported twice running: " + seen);
			}
		}
		context.waitTicks(10);
	}

	private static void expect(List<String> reports, String held, String when) {
		String last = reports.isEmpty() ? null : reports.getLast();
		if (!held.equals(last)) throw new AssertionError(when + " reported " + (last == null ? "nothing" : "\"" + last + "\"") + ", not \"" + held + "\": " + reports);
	}
}
