package justfatlard.pandorical.gametest;

import java.util.List;

import justfatlard.pandorical.client.component.TextComponent;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;

/** Wrapped text starts a new line where it was written to, blank ones kept, and still wraps at spaces. */
public final class LinesBreakWhereWritten implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		says(context, "Dear Ann,\n\nthe bread was good.\r\nFinn\n", 160, List.of("Dear Ann,", "", "the bread was good.", "Finn"));
		says(context, "one two three", context.computeOnClient(client -> client.font.width("one two")), List.of("one two", "three"));
		says(context, "unbreakable", 5, List.of("unbreakable"));
		System.out.println("[pandorical test] PASSED LinesBreakWhereWritten");
	}

	private static void says(ClientGameTestContext context, String text, int width, List<String> want) {
		List<String> got = context.computeOnClient(client -> TextComponent.wrapText(client.font, text, width));
		if (!got.equals(want)) throw new AssertionError("wrapped to " + got + ", not " + want);
	}
}
