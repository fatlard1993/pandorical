package justfatlard.pandorical.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import justfatlard.pandorical.api.ComponentBuilder;
import justfatlard.pandorical.api.ComponentType;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.ScreenBuilder;
import justfatlard.pandorical.protocol.ComponentDef;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;

/**
 * A Pandorical screen worked with the keyboard alone: Tab lands on its buttons in order, skips a
 * disabled one, and names a picture button by its tooltip; Enter presses the focused button, which
 * the server hears as a click; Tab reaches the text field, which becomes the screen's focus, takes
 * typing once Enter opens it, and lets Tab move on rather than typing it. In a scroll panel with
 * rows below its edge, Tab walks on to them and the panel scrolls them into view, and the up arrow
 * walks back and scrolls it back.
 */
public final class KeyboardReachesComponents implements FabricClientGameTest {
	private static final String TYPE = "pandorical-gametest:keyboard_reaches";
	private static final String LIST = "pandorical-gametest:keyboard_scrolls";
	private static final int ROWS = 6;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		List<String> heard = new CopyOnWriteArrayList<>();
		List<String> typed = new CopyOnWriteArrayList<>();
		PandoricalApi.screens().onAction(TYPE, "first", (player, data) -> heard.add("first"));
		PandoricalApi.screens().onAction(TYPE, "second", (player, data) -> heard.add("second"));
		PandoricalApi.screens().onAction(TYPE, "picture", (player, data) -> heard.add("picture"));
		PandoricalApi.screens().onAction(TYPE, "name", (player, data) -> typed.add(data.getOrDefault("text", "?")));
		List<String> offsets = new CopyOnWriteArrayList<>();
		PandoricalApi.screens().onAction(LIST, "list", (player, data) -> offsets.add(data.getOrDefault("scroll_offset", "?")));
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			world.getServer().runOnServer(s -> PandoricalApi.screens().open(connection.getServerPlayer(), new ScreenBuilder(TYPE)
				.size(120, 120)
				.button("first", 10, 10, 80, 20, Map.of("label", "First"))
				.button("off", 10, 32, 80, 20, Map.of("label", "Off", "enabled", "false"))
				.button("second", 10, 54, 80, 20, Map.of("label", "Second"))
				.button("picture", 92, 10, 20, 20, Map.of(ComponentType.PROP_ICON, "minecraft:icon/search", ComponentType.PROP_TOOLTIP, "Look closer"))
				.component(new ComponentBuilder("name", ComponentType.TEXT_INPUT).bounds(10, 80, 100, 20))
				.build()));
			context.waitTicks(10);

			context.getInput().pressKey(InputConstants.KEY_TAB);
			context.waitTicks(2);
			expectFocus(context, "First", "the first Tab");
			context.getInput().pressKey(InputConstants.KEY_RETURN);
			context.waitTicks(5);
			if (!heard.equals(List.of("first"))) throw new AssertionError("Enter on the first button was heard as " + heard);

			context.getInput().pressKey(InputConstants.KEY_TAB);
			context.waitTicks(2);
			expectFocus(context, "Second", "Tab past a disabled button");
			context.getInput().pressKey(InputConstants.KEY_TAB);
			context.waitTicks(2);
			expectFocus(context, "Look closer", "Tab onto a picture button");
			context.getInput().pressKey(InputConstants.KEY_SPACE);
			context.waitTicks(5);
			if (!heard.equals(List.of("first", "picture"))) throw new AssertionError("Space on the picture button was heard as " + heard);

			context.getInput().pressKey(InputConstants.KEY_TAB);
			context.waitTicks(2);
			boolean onField = context.computeOnClient(client -> client.gui.screen() != null && client.gui.screen().getFocused() instanceof EditBox);
			if (!onField) throw new AssertionError("Tab never made the text field the screen's focus: " + focused(context));
			context.getInput().pressKey(InputConstants.KEY_RETURN);
			context.getInput().typeChars("Oak");
			context.waitTicks(5);
			String last = typed.isEmpty() ? null : typed.getLast();
			if (!"Oak".equals(last)) throw new AssertionError("typing in the field sent " + typed);

			context.getInput().pressKey(InputConstants.KEY_TAB);
			context.waitTicks(2);
			expectFocus(context, "First", "Tab out of the field");
			if (!"Oak".equals(typed.getLast())) throw new AssertionError("Tab was typed into the field: " + typed);

			List<ComponentDef> rows = new ArrayList<>();
			for (int i = 0; i < ROWS; i++) {
				rows.add(new ComponentBuilder("row" + i, ComponentType.BUTTON).bounds(0, i * 22, 80, 20)
					.prop("label", "Row " + (i + 1)).build());
			}
			world.getServer().runOnServer(s -> PandoricalApi.screens().open(connection.getServerPlayer(), new ScreenBuilder(LIST)
				.size(120, 90)
				.scrollPanel("list", 10, 10, 100, 66, Map.of("item_height", "22", "visible_items", "3", "total_items", String.valueOf(ROWS)), rows)
				.build()));
			context.waitTicks(10);
			// Opened while the keyboard was in use, the game focuses its first widget itself.
			expectFocus(context, "Row 1", "the list opening after keys");
			for (int i = 2; i <= ROWS; i++) {
				context.getInput().pressKey(InputConstants.KEY_TAB);
				context.waitTicks(2);
				expectFocus(context, "Row " + i, "Tab number " + i + " in the list");
			}
			context.waitTicks(3);
			String scrolled = offsets.isEmpty() ? null : offsets.getLast();
			if (!"3".equals(scrolled)) throw new AssertionError("Tab to the last row left the list scrolled to " + offsets);
			for (int i = ROWS - 1; i >= 1; i--) {
				context.getInput().pressKey(InputConstants.KEY_UP);
				context.waitTicks(2);
				expectFocus(context, "Row " + i, "the up arrow back to row " + i);
			}
			context.waitTicks(3);
			if (!"0".equals(offsets.getLast())) throw new AssertionError("the up arrow to the first row left the list scrolled to " + offsets);
		}
		context.waitTicks(10);
	}

	private static void expectFocus(ClientGameTestContext context, String name, String after) {
		String now = focused(context);
		if (!name.equals(now)) throw new AssertionError(after + " focused " + now + ", not " + name);
	}

	private static String focused(ClientGameTestContext context) {
		return context.computeOnClient(client -> {
			var screen = client.gui.screen();
			if (screen == null) return "no screen";
			return screen.getFocused() instanceof AbstractWidget widget ? widget.getMessage().getString() : String.valueOf(screen.getFocused());
		});
	}
}
