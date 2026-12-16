package justfatlard.pandorical.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import justfatlard.pandorical.api.ComponentBuilder;
import justfatlard.pandorical.api.ComponentType;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.ScreenBuilder;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

/**
 * A text field that names a button with {@code submits} presses it on Enter while it is being
 * typed in, as a click on the button would: a password or a search is sent from the keyboard
 * without a Tab to the button. The Enter that opens a field the arrows landed on presses nothing.
 */
public final class EnterSubmits implements FabricClientGameTest {
	private static final String TYPE = "pandorical-gametest:enter_submits";

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		List<String> heard = new CopyOnWriteArrayList<>();
		PandoricalApi.screens().onAction(TYPE, "go", (player, data) -> heard.add("go " + data.getOrDefault("button", "?")));
		PandoricalApi.screens().onAction(TYPE, "word", (player, data) -> heard.add("text " + data.getOrDefault("text", "?")));
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			// Focused on open: it takes typing at once, so Enter after the word sends it.
			open(context, world, connection, true);
			context.getInput().typeChars("Hi");
			context.waitTicks(3);
			context.getInput().pressKey(InputConstants.KEY_RETURN);
			context.waitTicks(5);
			if (!heard.contains("go 0") || heard.indexOf("text Hi") < 0 || heard.indexOf("text Hi") > heard.indexOf("go 0")) {
				throw new AssertionError("Enter in a focused field did not press Go after the text: " + heard);
			}

			// Reached with the arrow keys, which leave a field waiting as the game's own do: the first
			// Enter opens it for typing and presses nothing.
			context.runOnClient(client -> client.gui.setScreen(null));
			context.waitTicks(5);
			heard.clear();
			open(context, world, connection, false);
			String opened = context.computeOnClient(client -> client.gui.screen() == null ? "none"
				: String.valueOf(client.gui.screen().getFocused()));
			for (int i = 0; i < 6 && !context.computeOnClient(client -> client.gui.screen() != null
					&& client.gui.screen().getFocused() instanceof net.minecraft.client.gui.components.EditBox); i++) {
				context.getInput().pressKey(InputConstants.KEY_DOWN);
				context.waitTicks(2);
			}
			context.getInput().pressKey(InputConstants.KEY_RETURN);
			context.waitTicks(3);
			if (heard.stream().anyMatch(line -> line.startsWith("go"))) {
				throw new AssertionError("the Enter that opened a field reached with the arrows pressed its button: " + heard + ", focus on open " + opened);
			}
			context.getInput().typeChars("Yo");
			context.waitTicks(3);
			context.getInput().pressKey(InputConstants.KEY_RETURN);
			context.waitTicks(5);
			if (!heard.contains("go 0") || !heard.contains("text Yo")) {
				throw new AssertionError("Enter in a field reached with the arrows did not press Go: " + heard);
			}
		}
		context.waitTicks(10);
	}

	private static void open(ClientGameTestContext context, TestSingleplayerContext world, TestServerConnection connection, boolean focused) {
		world.getServer().runOnServer(s -> PandoricalApi.screens().open(connection.getServerPlayer(), new ScreenBuilder(TYPE)
			.size(160, 60)
			.component(new ComponentBuilder("word", ComponentType.TEXT_INPUT).bounds(10, 10, 100, 20)
				.prop(ComponentType.PROP_FOCUSED, String.valueOf(focused))
				.prop(ComponentType.PROP_SUBMITS, "go"))
			.component(new ComponentBuilder("go", ComponentType.BUTTON).bounds(115, 10, 40, 20).prop("text", "Go"))
			.build()));
		context.waitTicks(10);
	}
}
