package justfatlard.pandorical.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import justfatlard.pandorical.api.PandoricalApi;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.resources.Identifier;

/**
 * A button a mod puts on the player's inventory is reached with Tab under the name the mod gave it,
 * pressed with Enter as a click presses it, and renamed for one player while the screen is open.
 */
public final class InventoryButtonsByKeys implements FabricClientGameTest {
	private static final Identifier MOD = Identifier.fromNamespaceAndPath("pandorical-gametest", "bell");

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		List<String> pressed = new CopyOnWriteArrayList<>();
		// Far off the panel's left edge, clear of any other mod's buttons.
		PandoricalApi.playerInventory().registerButton(MOD, "ring", -40, 4, 16, "R");
		PandoricalApi.playerInventory().nameButton(MOD, "ring", "Ring the bell");
		PandoricalApi.playerInventory().onButton(MOD, "ring", player -> pressed.add(player.getName().getString()));
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			context.runOnClient(client -> client.gui.setScreen(new InventoryScreen(client.player)));
			context.waitTicks(5);

			List<String> passed = new java.util.ArrayList<>();
			for (int i = 0; i < 120 && !"Ring the bell".equals(focused(context)); i++) {
				context.getInput().pressKey(InputConstants.KEY_TAB);
				passed.add(focused(context));
			}
			if (!"Ring the bell".equals(focused(context))) {
				String known = context.computeOnClient(client -> justfatlard.pandorical.client.inventory.ClientInventoryButtons.all() + " stand-ins "
					+ client.gui.screen().children().stream().filter(c -> c instanceof justfatlard.pandorical.client.inventory.InventoryButtonWidget).count());
				throw new AssertionError("Tab never reached the bell button by its name: " + passed.subList(Math.max(0, passed.size() - 8), passed.size()) + "; the client has " + known);
			}

			context.getInput().pressKey(InputConstants.KEY_RETURN);
			context.waitTicks(5);
			if (pressed.size() != 1) throw new AssertionError("Enter on the bell button reached the server " + pressed.size() + " times, not once");

			world.getServer().runOnServer(s -> PandoricalApi.playerInventory().setButtonName(connection.getServerPlayer(), MOD, "ring", "Rung"));
			context.waitTicks(5);
			if (!"Rung".equals(focused(context))) throw new AssertionError("the bell button renamed for this player reads " + focused(context));
		}
		context.waitTicks(10);
	}

	private static String focused(ClientGameTestContext context) {
		return context.computeOnClient(client -> {
			var screen = client.gui.screen();
			if (screen == null) return "no screen";
			var focus = screen.getFocused();
			while (focus instanceof net.minecraft.client.gui.components.events.ContainerEventHandler container && container.getFocused() != null && !(focus instanceof AbstractWidget)) {
				focus = container.getFocused();
			}
			return focus instanceof AbstractWidget widget ? widget.getMessage().getString() : String.valueOf(focus);
		});
	}
}
