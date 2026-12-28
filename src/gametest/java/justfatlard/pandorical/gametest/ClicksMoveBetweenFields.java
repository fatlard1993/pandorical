package justfatlard.pandorical.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import justfatlard.pandorical.api.ComponentBuilder;
import justfatlard.pandorical.api.ComponentType;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.ScreenBuilder;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.components.EditBox;

/** One click moves the typing from any text field to any other, whichever of them was typed in before. */
public final class ClicksMoveBetweenFields implements FabricClientGameTest {
	private static final String TYPE = "pandorical-gametest:clicks_move_between_fields";
	private static final int FIELDS = 3;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		Map<String, String> heard = new ConcurrentHashMap<>();
		for (int i = 0; i < FIELDS; i++) {
			String field = "field" + i;
			PandoricalApi.screens().onAction(TYPE, field, (player, data) -> heard.put(field, data.getOrDefault("text", "")));
		}
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			ScreenBuilder screen = new ScreenBuilder(TYPE).size(160, 100);
			for (int i = 0; i < FIELDS; i++) screen.component(new ComponentBuilder("field" + i, ComponentType.TEXT_INPUT).bounds(10, 10 + 25 * i, 100, 20));
			world.getServer().runOnServer(s -> PandoricalApi.screens().open(connection.getServerPlayer(), screen.build()));
			context.waitTicks(10);
			String[] typed = {"", "", ""};
			for (int[] move : new int[][] {{0, 1}, {1, 0}, {0, 2}, {2, 1}, {1, 2}, {2, 0}}) {
				for (int field : move) {
					click(context, field);
					context.getInput().typeChars("x");
					context.waitTicks(3);
					typed[field] += "x";
					if (!typed[field].equals(heard.get("field" + field))) {
						throw new AssertionError("going from field " + move[0] + " to field " + move[1] + ", one click in field " + field + " did not put the typing there: " + heard);
					}
				}
			}
		}
		context.waitTicks(10);
	}

	private static void click(ClientGameTestContext context, int field) {
		double[] at = context.computeOnClient(client -> {
			EditBox box = client.gui.screen().children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast)
				.sorted(java.util.Comparator.comparingInt(EditBox::getY)).toList().get(field);
			double scale = client.getWindow().getGuiScale();
			return new double[] {(box.getX() + box.getWidth() / 2.0) * scale, (box.getY() + box.getHeight() / 2.0) * scale};
		});
		context.getInput().setCursorPos(at[0], at[1]);
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(3);
	}
}
