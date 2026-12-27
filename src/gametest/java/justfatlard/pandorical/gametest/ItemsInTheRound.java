package justfatlard.pandorical.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import justfatlard.pandorical.api.ComponentBuilder;
import justfatlard.pandorical.api.ComponentType;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.ScreenBuilder;
import justfatlard.pandorical.client.component.ItemViewComponent;
import justfatlard.pandorical.client.screen.PandoricalScreen;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;

/** An item view turns by itself, by the hand that drags it, and stays as it was left; a click stops it and sets it off again. */
public final class ItemsInTheRound implements FabricClientGameTest {
	private static final int SIZE = 120;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		Smoke.run(context, "pandorical", session -> {
			session.onServer(server -> PandoricalApi.screens().open(session.player(), new ScreenBuilder("pandorical-gametest:item_view").size(SIZE, SIZE)
				.component(new ComponentBuilder("view", ComponentType.ITEM_VIEW).bounds(0, 0, SIZE, SIZE).prop(ComponentType.PROP_ITEM_ID, "minecraft:crafting_table"))
				.build()));
			context.waitFor(client -> client.gui.screen() instanceof PandoricalScreen);
			context.waitTicks(5);
			float first = yaw(context);
			context.waitTicks(20);
			check(yaw(context) != first, "an item view does not turn by itself");
			context.takeScreenshot("item-view");

			click(context, 0, 0);
			float stopped = yaw(context);
			context.waitTicks(10);
			check(yaw(context) == stopped, "a click did not stop an item view turning");
			click(context, 0, 0);
			context.waitTicks(10);
			check(yaw(context) != stopped, "a second click did not set an item view turning again");

			float before = yaw(context), over = context.computeOnClient(client -> view(client).pitch());
			click(context, 20, 10);
			float dragged = yaw(context);
			check(Math.abs(dragged - before) > 15, "an item view dragged across turned from " + before + " to " + dragged);
			check(context.computeOnClient(client -> view(client).pitch()) > over, "an item view dragged down did not tip");
			context.waitTicks(10);
			check(yaw(context) == dragged, "an item view did not stay as it was dragged");
			context.runOnClient(client -> client.gui.screen().onClose());
			System.out.println("[pandorical test] PASSED ItemsInTheRound");
		});
	}

	/** Pressed in the middle, taken this far, let go. */
	private static void click(ClientGameTestContext context, int across, int down) {
		context.runOnClient(client -> {
			ItemViewComponent view = view(client);
			double x = view.getX() + SIZE / 2.0, y = view.getY() + SIZE / 2.0;
			MouseButtonInfo left = new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0);
			client.gui.screen().mouseClicked(new MouseButtonEvent(x, y, left), false);
			client.gui.screen().mouseReleased(new MouseButtonEvent(x + across, y + down, left));
		});
	}

	private static float yaw(ClientGameTestContext context) {
		return context.computeOnClient(client -> view(client).yaw());
	}

	private static ItemViewComponent view(net.minecraft.client.Minecraft client) {
		try {
			var held = PandoricalScreen.class.getDeclaredField("components");
			held.setAccessible(true);
			Object components = held.get(client.gui.screen());
			var list = components.getClass().getDeclaredField("components");
			list.setAccessible(true);
			for (Object component : (List<?>) list.get(components)) if (component instanceof ItemViewComponent view) return view;
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("could not look through the screen", e);
		}
		throw new AssertionError("no item view on the screen");
	}

	private static void check(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}
}
