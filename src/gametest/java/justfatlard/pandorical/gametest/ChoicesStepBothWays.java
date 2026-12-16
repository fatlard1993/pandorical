package justfatlard.pandorical.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import java.lang.reflect.Constructor;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.IntConsumer;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.network.chat.Component;

/**
 * A choice on the client settings page steps backward from any hands, not only with Shift held:
 * a right-click (a pad's second button) and the left arrow step back, the right arrow and a click
 * forward.
 */
public final class ChoicesStepBothWays implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		List<Integer> steps = new CopyOnWriteArrayList<>();
		context.runOnClient(client -> {
			AbstractWidget choice;
			try {
				Class<?> type = Class.forName("justfatlard.pandorical.client.mods.ClientSettingsScreen$ChoiceButton");
				Constructor<?> make = type.getDeclaredConstructor(int.class, int.class, int.class, Component.class, IntConsumer.class);
				make.setAccessible(true);
				choice = (AbstractWidget) make.newInstance(0, 0, 100, Component.literal("Choice"), (IntConsumer) steps::add);
			} catch (ReflectiveOperationException e) {
				throw new AssertionError("the settings page has no two-way choice button", e);
			}
			// A widget is under the pointer only while the mouse is the hands in use, as it is for a real click.
			client.setLastInputType(net.minecraft.client.InputType.MOUSE);
			choice.mouseClicked(new MouseButtonEvent(10, 10, new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0)), false);
			choice.mouseClicked(new MouseButtonEvent(10, 10, new MouseButtonInfo(InputConstants.MOUSE_BUTTON_RIGHT, 0)), false);
			choice.setFocused(true);
			choice.keyPressed(new KeyEvent(InputConstants.KEY_LEFT, 0, 0, false));
			choice.keyPressed(new KeyEvent(InputConstants.KEY_RIGHT, 0, 0, false));
		});
		if (!steps.equals(List.of(1, -1, -1, 1))) throw new AssertionError("a click, a right-click, left and right stepped a choice by " + steps + ", not [1, -1, -1, 1]");
	}
}
