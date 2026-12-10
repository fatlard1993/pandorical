package justfatlard.pandorical.gametest;

import justfatlard.pandorical.api.ComponentBuilder;
import justfatlard.pandorical.api.ComponentType;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.PixelCanvas;
import justfatlard.pandorical.api.ScreenBuilder;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * A stroke painted and the screen left before the canvas's next report: the stroke still reaches
 * the server, whether the player closed the screen or something else replaced it. Painted and left
 * inside one client step, so no tick can report it first and the closing report is all it has.
 */
public final class CanvasLastStroke implements FabricClientGameTest {
	private static final String TYPE = "pandorical-gametest:canvas_last_stroke";
	private static final int SIZE = 40;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		List<Map<String, String>> strokes = new CopyOnWriteArrayList<>();
		List<Map<String, String>> picks = new CopyOnWriteArrayList<>();
		PandoricalApi.screens().onAction(TYPE, "canvas", (player, data) -> {
			if (data.containsKey(PixelCanvas.ACTION_ANCHORS)) strokes.add(Map.copyOf(data));
			if (data.containsKey(PixelCanvas.ACTION_PICK)) picks.add(Map.copyOf(data));
		});
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();

			open(context, world, connection);
			context.runOnClient(client -> {
				dab(client);
				client.gui.screen().onClose();
			});
			context.waitTicks(10);
			if (strokes.size() != 1) throw new AssertionError("a stroke painted just before the screen was closed reached the server " + strokes.size() + " times, not once");

			open(context, world, connection);
			context.runOnClient(client -> {
				dab(client);
				client.gui.setScreen(null);
			});
			context.waitTicks(10);
			if (strokes.size() != 2) throw new AssertionError("a stroke painted just before the screen was replaced did not reach the server: " + strokes.size() + " strokes in all");

			// A right-click says which cell it was on as well as its colour, for a grid whose cells are things
			open(context, world, connection);
			context.runOnClient(client -> {
				var canvas = canvas(client);
				double x = canvas.getX() + canvas.getWidth() / 2.0 + 1, y = canvas.getY() + canvas.getHeight() / 2.0 + 1;
				client.gui.screen().mouseClicked(new MouseButtonEvent(x, y, new MouseButtonInfo(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT, 0)), false);
				client.gui.setScreen(null);
			});
			context.waitTicks(10);
			if (picks.size() != 1) throw new AssertionError("a right-click on the canvas reached the server " + picks.size() + " times, not once");
			if (!"4,4".equals(picks.get(0).get(PixelCanvas.ACTION_AT))) throw new AssertionError("a right-click on the middle cell of eight said it was at " + picks.get(0));
		}
		context.waitTicks(10);
	}

	private static void open(ClientGameTestContext context, TestSingleplayerContext world, TestServerConnection connection) {
		world.getServer().runOnServer(s -> PandoricalApi.screens().open(connection.getServerPlayer(), new ScreenBuilder(TYPE)
			.size(SIZE, SIZE)
			.component(new ComponentBuilder("canvas", ComponentType.PIXEL_CANVAS).bounds(0, 0, SIZE, SIZE)
				.prop(ComponentType.PROP_CANVAS_COLUMNS, "8")
				.prop(ComponentType.PROP_CANVAS_ROWS, "8")
				.prop(ComponentType.PROP_CANVAS_PALETTE, "#FF000000,#FFFFFFFF")
				.prop(ComponentType.PROP_CANVAS_PIXELS, PixelCanvas.encode(new byte[64]))
				.prop(ComponentType.PROP_CANVAS_SUPPLY, PixelCanvas.encodeSupply(new int[] {PixelCanvas.UNLIMITED, PixelCanvas.UNLIMITED}))
				.prop(ComponentType.PROP_CANVAS_INK, "1")
				.prop(ComponentType.PROP_CANVAS_BRUSH, "1")
				.prop(ComponentType.PROP_CANVAS_ACK, "0"))
			.build()));
		context.waitFor(client -> client.gui.screen() instanceof justfatlard.pandorical.client.screen.PandoricalScreen);
		context.waitTicks(5);
	}

	/** One dab of ink in the middle of the canvas, clicked where the canvas itself says it is. */
	private static void dab(net.minecraft.client.Minecraft client) {
		var canvas = canvas(client);
		double x = canvas.getX() + canvas.getWidth() / 2.0, y = canvas.getY() + canvas.getHeight() / 2.0;
		if (!client.gui.screen().mouseClicked(new MouseButtonEvent(x, y, new MouseButtonInfo(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT, 0)), false)) {
			throw new AssertionError("the click at the canvas's middle, " + x + ", " + y + ", painted nothing");
		}
	}

	private static justfatlard.pandorical.client.component.AbstractComponent canvas(net.minecraft.client.Minecraft client) {
		try {
			var screenField = justfatlard.pandorical.client.screen.PandoricalScreen.class.getDeclaredField("components");
			screenField.setAccessible(true);
			Object held = screenField.get(client.gui.screen());
			var listField = held.getClass().getDeclaredField("components");
			listField.setAccessible(true);
			for (Object component : (List<?>) listField.get(held)) {
				if (component instanceof justfatlard.pandorical.client.component.AbstractComponent found && "canvas".equals(found.getId())) return found;
			}
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("could not find the canvas on the screen", e);
		}
		throw new AssertionError("no canvas on the screen");
	}
}
