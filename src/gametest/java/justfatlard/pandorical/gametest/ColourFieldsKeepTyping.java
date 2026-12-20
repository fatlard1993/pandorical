package justfatlard.pandorical.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.concurrent.atomic.AtomicInteger;
import justfatlard.pandorical.client.mods.ClientSettingsScreen;
import justfatlard.pandorical.client.settings.ClientSettings;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.InputType;
import net.minecraft.client.gui.components.EditBox;

/**
 * A colour on the client settings page takes a whole hex code from a player who tabbed to it: the page
 * rebuilds on each key to show the swatch, and the field keeps the caret through it.
 */
public final class ColourFieldsKeepTyping implements FabricClientGameTest {
	private static final String MOD = "pandorical-colour-typing";
	private static final AtomicInteger COLOUR = new AtomicInteger(0xFF336699);

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		ClientSettings.INSTANCE.group(MOD, "Colour typing")
			.color("tint", "Tint", "", false, COLOUR::get, COLOUR::set);
		context.runOnClient(client -> {
			ClientSettingsScreen screen = new ClientSettingsScreen(client.gui.screen(), ClientSettings.INSTANCE.groupOf(MOD));
			client.gui.setScreen(screen);
			EditBox field = screen.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast)
				.findFirst().orElseThrow(() -> new AssertionError("the colour setting drew no field"));
			screen.setFocused(field);
			client.setLastInputType(InputType.KEYBOARD_TAB);
		});
		context.waitTicks(2);
		for (int i = 0; i < 7; i++) context.getInput().pressKey(InputConstants.KEY_BACKSPACE);
		context.getInput().typeChars("#123456");
		context.waitTicks(2);
		String focused = context.computeOnClient(client -> client.gui.screen().getFocused() instanceof EditBox box
			? "field holding " + box.getValue() : String.valueOf(client.gui.screen().getFocused()));
		context.runOnClient(client -> client.gui.setScreen(null));
		if (COLOUR.get() != 0xFF123456) {
			throw new AssertionError("typing #123456 into a colour left it at " + Integer.toHexString(COLOUR.get()) + ", focus on " + focused);
		}
	}
}
