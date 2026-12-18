package justfatlard.pandorical.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import justfatlard.pandorical.api.ComponentBuilder;
import justfatlard.pandorical.api.ComponentType;
import justfatlard.pandorical.api.NavigableScreen;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.PixelCanvas;
import justfatlard.pandorical.api.ScreenBuilder;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.components.AbstractWidget;

/**
 * A canvas painted with the keyboard alone: Tab reaches it and the narrator names it, Space paints
 * the middle cell, Shift with an arrow paints the way it moves, and Shift with Space picks the
 * colour of the cell it is on. Each Space, and each run of arrows with Shift held, is a stroke of
 * its own, its first report saying so. On a canvas stroking along rows, Shift with up or down only
 * moves. For a pointer driven by a pad, the canvas says it is a grid of cells to step across; one
 * with no ink to paint with is no stop at all.
 */
public final class CanvasByKeys implements FabricClientGameTest {
	private static final String TYPE = "pandorical-gametest:canvas_by_keys";

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		List<String> strokes = new CopyOnWriteArrayList<>();
		List<String> picks = new CopyOnWriteArrayList<>();
		List<Boolean> begins = new CopyOnWriteArrayList<>();
		PandoricalApi.screens().onAction(TYPE, "canvas", (player, data) -> {
			if (data.containsKey(PixelCanvas.ACTION_ANCHORS)) {
				strokes.add(data.get(PixelCanvas.ACTION_ANCHORS));
				begins.add(PixelCanvas.Stroke.fromAction(data).begins());
			}
			if (data.containsKey(PixelCanvas.ACTION_PICK)) picks.add(data.get(PixelCanvas.ACTION_AT));
		});
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			open(context, world, connection, "1", ComponentType.CANVAS_STROKE_FREE);
			focusCanvas(context);

			context.getInput().pressKey(InputConstants.KEY_SPACE);
			context.waitTicks(5);
			if (!strokes.equals(List.of("4,4"))) throw new AssertionError("Space on the canvas painted " + strokes + ", not the middle cell");

			context.getInput().holdKey(InputConstants.KEY_LSHIFT);
			context.getInput().pressKey(InputConstants.KEY_RIGHT);
			context.waitTicks(5);
			if (strokes.size() != 2 || !strokes.get(1).contains("5,4")) throw new AssertionError("Shift and the right arrow painted " + strokes + ", not on to the next cell");
			context.getInput().pressKey(InputConstants.KEY_SPACE);
			context.getInput().releaseKey(InputConstants.KEY_LSHIFT);
			context.waitTicks(5);
			if (strokes.size() != 2) throw new AssertionError("Shift and Space painted as well as picking: " + strokes);
			if (!picks.equals(List.of("5,4"))) throw new AssertionError("Shift and Space picked " + picks + ", not the cell the cursor was on");
			if (!begins.equals(List.of(true, true))) throw new AssertionError("a Space and a run of Shift and arrows did not each begin a stroke: " + begins);

			// Along rows: Shift and down moves without painting, and Shift and right paints along the row it is on
			open(context, world, connection, "1", ComponentType.CANVAS_STROKE_ROW);
			focusCanvas(context);
			strokes.clear();
			context.getInput().holdKey(InputConstants.KEY_LSHIFT);
			context.getInput().pressKey(InputConstants.KEY_DOWN);
			context.waitTicks(5);
			if (!strokes.isEmpty()) throw new AssertionError("Shift and down on a canvas stroking along rows painted " + strokes);
			context.getInput().pressKey(InputConstants.KEY_RIGHT);
			context.getInput().pressKey(InputConstants.KEY_RIGHT);
			context.getInput().releaseKey(InputConstants.KEY_LSHIFT);
			context.waitTicks(5);
			if (!String.join(";", strokes).equals("4,5;5,5;6,5")) throw new AssertionError("Shift and right twice, a row down, painted " + strokes + ", not along that row");

			int cell = context.computeOnClient(client -> client.gui.screen() instanceof NavigableScreen navigable
				? navigable.navRegions().stream().filter(r -> r.id().equals("canvas")).mapToInt(NavigableScreen.NavRegion::cell).findFirst().orElse(-1) : -2);
			if (cell != 5) throw new AssertionError("the canvas told a navigator its cells are " + cell + " wide, not 5");

			open(context, world, connection, "-1", ComponentType.CANVAS_STROKE_FREE);
			int regions = context.computeOnClient(client -> client.gui.screen() instanceof NavigableScreen navigable ? navigable.navRegions().size() : -1);
			if (regions != 0) throw new AssertionError("a canvas with no ink offered a navigator " + regions + " stops");
		}
		context.waitTicks(10);
	}

	private static void focusCanvas(ClientGameTestContext context) {
		for (int i = 0; i < 3 && !"Canvas, 8 by 8".equals(focused(context)); i++) {
			context.getInput().pressKey(InputConstants.KEY_TAB);
			context.waitTicks(2);
		}
		if (!"Canvas, 8 by 8".equals(focused(context))) throw new AssertionError("Tab never reached the canvas: " + focused(context));
	}

	private static void open(ClientGameTestContext context, TestSingleplayerContext world, TestServerConnection connection, String ink, String stroke) {
		world.getServer().runOnServer(s -> PandoricalApi.screens().open(connection.getServerPlayer(), new ScreenBuilder(TYPE)
			.size(40, 40)
			.component(new ComponentBuilder("canvas", ComponentType.PIXEL_CANVAS).bounds(0, 0, 40, 40)
				.prop(ComponentType.PROP_CANVAS_COLUMNS, "8")
				.prop(ComponentType.PROP_CANVAS_ROWS, "8")
				.prop(ComponentType.PROP_CANVAS_PALETTE, "#FF000000,#FFFFFFFF")
				.prop(ComponentType.PROP_CANVAS_PIXELS, PixelCanvas.encode(new byte[64]))
				.prop(ComponentType.PROP_CANVAS_INK, ink)
				.prop(ComponentType.PROP_CANVAS_BRUSH, "1")
				.prop(ComponentType.PROP_CANVAS_STROKE, stroke)
				.prop(ComponentType.PROP_CANVAS_ACK, "0"))
			.build()));
		context.waitTicks(10);
	}

	private static String focused(ClientGameTestContext context) {
		return context.computeOnClient(client -> {
			var screen = client.gui.screen();
			if (screen == null) return "no screen";
			return screen.getFocused() instanceof AbstractWidget widget ? widget.getMessage().getString() : String.valueOf(screen.getFocused());
		});
	}
}
