package justfatlard.pandorical.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import justfatlard.pandorical.client.actions.ActionMenus;
import justfatlard.pandorical.client.keybind.KeybindManager;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;

/**
 * A mouse button can be chosen wherever a key is: as the key that opens an action menu, which
 * then opens on that button, and as a server's keybind when the server asks for one to be bound.
 * The left button never is, since it is what the player clicks about the screen with meanwhile.
 */
public final class MouseButtonsBind implements FabricClientGameTest {
	private static final int MIDDLE = 2;
	private static final int SIDE = 4;
	private static final int SLOT = 9;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			world.getConnection().waitForChunksRender();

			String chosen = context.computeOnClient(client -> {
				ActionMenus.mine().clear();
				ActionMenus.Menu menu = new ActionMenus.Menu();
				menu.name = "Mouse menu";
				ActionMenus.Entry probe = new ActionMenus.Entry();
				probe.label = "Probe";
				probe.command = "/actionmenuprobe";
				menu.buttons.add(probe);
				ActionMenus.mine().add(menu);
				Screen editor = editor(menu);
				client.gui.setScreen(editor);
				Button key = editor.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
					.filter(button -> button.getMessage().getString().startsWith("Opens with")).findFirst()
					.orElseThrow(() -> new AssertionError("the menu editor has no key button"));
				key.onPress(new net.minecraft.client.input.KeyEvent(257, 0, 0, false));
				editor.mouseClicked(click(InputConstants.MOUSE_BUTTON_LEFT), false);
				String afterLeft = menu.key;
				editor.mouseClicked(click(MIDDLE), false);
				client.gui.setScreen(null);
				return afterLeft + "|" + menu.key;
			});
			String middle = InputConstants.Type.MOUSE.getOrCreate(MIDDLE).getName();
			if (!chosen.equals("|" + middle)) {
				throw new AssertionError("the menu editor took " + chosen + " for its key, not the middle button alone (" + middle + ")");
			}

			context.waitTicks(2);
			String opened = context.computeOnClient(client -> {
				ActionMenus.mousePressed(InputConstants.PRESS, MIDDLE);
				Screen screen = client.gui.screen();
				client.gui.setScreen(null);
				return screen == null ? "nothing" : screen.getClass().getSimpleName();
			});
			if (!opened.equals("ActionMenuScreen")) {
				throw new AssertionError("the menu's middle button opened " + opened);
			}

			String bound = context.computeOnClient(client -> {
				KeyMapping slot = KeybindManager.poolMapping(SLOT);
				InputConstants.Key was = InputConstants.getKey(slot.saveString());
				KeybindManager.handleRebindRequest(SLOT);
				boolean tookLeft = KeybindManager.captureMouse(InputConstants.MOUSE_BUTTON_LEFT);
				boolean tookSide = KeybindManager.captureMouse(SIDE);
				String name = slot.saveString();
				slot.setKey(was);
				KeyMapping.resetMapping();
				KeybindManager.handleRebindRequest(-1);
				return tookLeft + " " + tookSide + " " + name;
			});
			String side = InputConstants.Type.MOUSE.getOrCreate(SIDE).getName();
			if (!bound.equals("false true " + side)) {
				throw new AssertionError("a server's rebind took the mouse as " + bound + ", not the side button alone");
			}
			context.runOnClient(client -> ActionMenus.mine().clear());
		}
		context.waitTicks(10);
	}

	private static MouseButtonEvent click(int button) {
		return new MouseButtonEvent(1, 1, new MouseButtonInfo(button, 0));
	}

	private static Screen editor(ActionMenus.Menu menu) {
		try {
			Class<?> type = Class.forName("justfatlard.pandorical.client.actions.MenuEditScreen");
			Constructor<?> make = type.getDeclaredConstructor(Screen.class, ActionMenus.Menu.class);
			make.setAccessible(true);
			return (Screen) make.newInstance(null, menu);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}
}
