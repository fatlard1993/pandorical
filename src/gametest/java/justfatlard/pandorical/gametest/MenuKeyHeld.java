package justfatlard.pandorical.gametest;

import java.util.concurrent.atomic.AtomicBoolean;
import justfatlard.pandorical.client.actions.ActionMenus;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

/**
 * A key button in an action menu holds its key while the input that pressed it is still down,
 * and lets go a moment after when nothing holds it: sneak pressed from a menu and held stays a
 * sneak. The press is made with a mod's own hold source, as a pad's A would make it.
 */
public final class MenuKeyHeld implements FabricClientGameTest {

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		AtomicBoolean held = new AtomicBoolean();
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			world.getConnection().waitForChunksRender();
			context.runOnClient(client -> ActionMenus.holdWhile("pandorical-gametest", held::get));

			press(context);
			context.waitTicks(6);
			if (context.computeOnClient(client -> client.options.keyShift.isDown())) {
				throw new AssertionError("a key pressed from a menu and not held stayed down");
			}

			held.set(true);
			press(context);
			context.waitTicks(10);
			if (!context.computeOnClient(client -> client.options.keyShift.isDown())) {
				throw new AssertionError("a key pressed from a menu let go while the button that pressed it was held");
			}
			held.set(false);
			context.waitTicks(2);
			if (context.computeOnClient(client -> client.options.keyShift.isDown())) {
				throw new AssertionError("a key held from a menu stayed down once the button was let go");
			}
		} finally {
			context.runOnClient(client -> ActionMenus.holdWhile("pandorical-gametest", null));
		}
		context.waitTicks(10);
	}

	private static void press(ClientGameTestContext context) {
		context.runOnClient(client -> {
			ActionMenus.Entry sneak = new ActionMenus.Entry();
			sneak.type = ActionMenus.KEY;
			sneak.keyMapping = "key.sneak";
			ActionMenus.run(sneak);
		});
	}
}
