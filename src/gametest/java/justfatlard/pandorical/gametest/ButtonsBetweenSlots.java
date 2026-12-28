package justfatlard.pandorical.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.ScreenBuilder;
import justfatlard.pandorical.client.screen.PandoricalContainerScreen;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** A button another mod puts between a screen's slots gets its click, and the slots around it are clicked, dragged over and dropped from as before. */
public final class ButtonsBetweenSlots implements FabricClientGameTest {
	private static final String TYPE = "pandorical-gametest:slots_either_side";
	private static volatile boolean running;
	private static final int WIDTH = 176, BUTTON_X = 60, SIDE = 20;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		AtomicInteger pressed = new AtomicInteger();
		ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
			if (!running || !(screen instanceof PandoricalContainerScreen ours)) return;
			Screens.getWidgets(screen).add(Button.builder(Component.literal("B"), button -> pressed.incrementAndGet())
				.bounds(ours.getPanelX() + BUTTON_X, ours.getPanelY() + 20, SIDE, SIDE).build());
		});
		List<String> wrong = new ArrayList<>();
		running = true;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			world.getServer().runOnServer(s -> {
				SimpleContainer held = new SimpleContainer(new ItemStack(Items.EGG, 3), ItemStack.EMPTY);
				PandoricalApi.screens().openContainer(connection.getServerPlayer(), new ScreenBuilder(TYPE).size(WIDTH, 60).container(2, true)
					.inventoryGrid("left", 8, 20, 1, 1, 0).inventoryGrid("right", 150, 20, 1, 1, 1).build(), held, Set.of());
			});
			context.waitForScreen(PandoricalContainerScreen.class);
			context.waitTicks(5);
			click(context, BUTTON_X + SIDE / 2, 20 + SIDE / 2);
			if (pressed.get() != 1) wrong.add("a button between the slots was pressed " + pressed.get() + " times by one click");
			click(context, 8 + 9, 20 + 9);
			int held = context.computeOnClient(c -> c.player.containerMenu.getCarried().getCount());
			if (held != 3) wrong.add("the slot left of it gave " + held + " of its 3 eggs");
			click(context, 110, 20 + 9);
			held = context.computeOnClient(c -> c.player.containerMenu.getCarried().getCount());
			if (held != 3) wrong.add("a click on nothing between the slots left " + held + " of 3 eggs in hand");
			click(context, 150 + 9, 20 + 9);
			int there = context.computeOnClient(c -> c.player.containerMenu.getSlot(1).getItem().getCount());
			if (there != 3) wrong.add("the slot right of it took " + there + " of the 3 eggs");
			// Picked up again and spread over both slots, across the gap and the button in it.
			click(context, 150 + 9, 20 + 9);
			move(context, 8 + 9, 20 + 9);
			context.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
			for (int x : new int[] {8 + 10, 40, BUTTON_X + SIDE / 2, 110, 150 + 9, 150 + 10}) move(context, x, 20 + 9);
			context.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
			context.waitTicks(5);
			String spread = context.computeOnClient(c -> c.player.containerMenu.getSlot(0).getItem().getCount() + " and "
				+ c.player.containerMenu.getSlot(1).getItem().getCount() + ", " + c.player.containerMenu.getCarried().getCount() + " in hand");
			if (!spread.equals("1 and 1, 1 in hand")) wrong.add("3 eggs dragged from slot to slot came out " + spread);
			if (pressed.get() > 1) wrong.add("the drag pressed the button");
			click(context, -30, 20);
			held = context.computeOnClient(c -> c.player.containerMenu.getCarried().getCount());
			if (held != 0) wrong.add("a click outside the panel left " + held + " eggs in hand");
			world.getServer().runOnServer(s -> connection.getServerPlayer().closeContainer());
			context.waitTicks(5);
		} finally {
			running = false;
		}
		if (!wrong.isEmpty()) throw new AssertionError(String.join("; ", wrong));
	}

	/** Left click at a place on the panel. */
	private static void click(ClientGameTestContext context, int x, int y) {
		move(context, x, y);
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		// Long enough that the next click is not the second of a double.
		context.waitTicks(10);
	}

	private static void move(ClientGameTestContext context, int x, int y) {
		double[] at = context.computeOnClient(c -> {
			PandoricalContainerScreen screen = (PandoricalContainerScreen) c.gui.screen();
			double scale = c.getWindow().getGuiScale();
			return new double[] {(screen.getPanelX() + x) * scale, (screen.getPanelY() + y) * scale};
		});
		context.getInput().setCursorPos(at[0], at[1]);
		context.waitTicks(2);
	}
}
