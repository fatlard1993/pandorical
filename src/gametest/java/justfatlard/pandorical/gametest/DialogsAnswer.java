package justfatlard.pandorical.gametest;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import justfatlard.pandorical.api.DialogApi;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.protocol.ScreenActionC2S;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.server.level.ServerPlayer;

/**
 * The shared dialog's round trip: opened on the player's screen, a button press reaching whoever opened
 * it once and closing it, a button it never offered ignored with the dialog left open, one dialog opened
 * over another telling the old one it was walked away from while the new one is open, and closing it
 * telling the opener so, after which a press is heard by nobody.
 */
public final class DialogsAnswer implements FabricClientGameTest {

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, "pandorical", session -> {
			List<String> heard = new CopyOnWriteArrayList<>();
			DialogApi.Dialog dialog = new DialogApi.Dialog("Tess", "Bring me three iron and I'll mend it.",
				new DialogApi.Hint("minecraft:iron_ingot", 3, "» Bring: 3x Iron Ingot"),
				new DialogApi.Choice("Hand it over", "#5CC85C", null), new DialogApi.Icon("minecraft:iron_ingot", 3),
				List.of(DialogApi.Choice.of("Not now"), DialogApi.Choice.of("Who are you?")));

			session.onServer(server -> PandoricalApi.dialogs().open(session.player(), dialog,
				(who, index) -> heard.add("first:" + index)));
			session.waitTicks(5);
			String first = screen(session);
			check(first != null && first.startsWith("pandorical_dialog:"), "the dialog did not open: " + first);
			check(dialog.answers() == 3, "a pinned answer and two choices count as " + dialog.answers());

			press(session, first, "answer:7");
			session.waitTicks(3);
			check(heard.isEmpty(), "a button the dialog never offered was heard: " + heard);
			check(first.equals(screen(session)), "a button it never offered closed the dialog");

			press(session, first, "answer:2");
			session.waitTicks(3);
			check(heard.equals(List.of("first:2")), "the last choice was heard as " + heard);
			check(screen(session) == null, "the dialog stayed open after it was answered");
			press(session, first, "answer:0");
			session.waitTicks(3);
			check(heard.size() == 1, "a dialog already answered was answered again: " + heard);

			// One over another: the old one is told it was walked away from, and by then the new one is open.
			session.onServer(server -> {
				ServerPlayer player = session.player();
				PandoricalApi.dialogs().open(player, dialog, (who, index) ->
					heard.add("second:" + index + (PandoricalApi.dialogs().isOpen(who) ? ":open" : ":none")));
				PandoricalApi.dialogs().open(player, new DialogApi.Dialog("Tess", "On second thought...", List.of(DialogApi.Choice.of("OK"))),
					(who, index) -> heard.add("third:" + index + (PandoricalApi.dialogs().isOpen(who) ? ":open" : ":none")));
			});
			session.waitTicks(5);
			check(heard.contains("second:" + DialogApi.WALKED_AWAY + ":open"), "the dialog taken over was told " + heard);
			String third = screen(session);
			check(third != null && !third.equals(first), "the dialog opened over another is not showing: " + third);

			session.onServer(server -> PandoricalApi.dialogs().close(session.player()));
			session.waitTicks(3);
			check(heard.contains("third:" + DialogApi.WALKED_AWAY + ":none"), "closing it told " + heard);
			check(screen(session) == null, "closing it left a screen open");
			int before = heard.size();
			press(session, third, "answer:0");
			session.waitTicks(3);
			check(heard.size() == before, "a press on a closed dialog was heard: " + heard);
			System.out.println("[pandorical test] a dialog was answered once, ignored a made-up button, told the one it replaced, and told its closing");
		});
		System.out.println("[pandorical test] PASSED DialogsAnswer");
	}

	private static String screen(Smoke.Session session) {
		String[] id = new String[1];
		session.onServer(server -> id[0] = PandoricalApi.screensImpl().openScreenId(session.player().getUUID()));
		return id[0];
	}

	private static void press(Smoke.Session session, String screen, String component) {
		session.onServer(server -> PandoricalApi.screensImpl().handleAction(session.player(), new ScreenActionC2S(screen, component, "click", Map.of())));
	}

	private static void check(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}
}
