package justfatlard.pandorical.gametest;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import justfatlard.pandorical.actions.ActionMenuRegistry;
import justfatlard.pandorical.settings.SettingsRegistry;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.minecraft.server.players.NameAndId;

/**
 * A button whose command is an op's is left off the menus of a player who isn't one, whether the
 * op's word is the command itself or a word under one anybody may run, and is on an op's. A command
 * that fails for some other reason is left to fail as it always did. Each refusal sits beside the
 * same button for an op, so a check that refused everything would fail here too.
 */
public final class OpsButtonsLeftOff implements FabricClientGameTest {

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, "pandorical", session -> {
			AtomicReference<String> complaint = new AtomicReference<>();
			session.onServer(server -> {
				FakePlayer someone = FakePlayer.get(session.player().level(), new GameProfile(UUID.randomUUID(), "Someone"));
				NameAndId who = new NameAndId(someone.getGameProfile());
				try {
					server.getPlayerList().deop(who);
					check(ActionMenuRegistry.usable(someone, "actionmenuprobe"), "a command anybody may run was left off");
					check(ActionMenuRegistry.usable(someone, "/actionmenuprobe"), "a leading slash made a command unusable");
					check(!ActionMenuRegistry.usable(someone, "actionmenuprobe op"), "an op's word under a command was offered to a player who isn't one");
					check(!ActionMenuRegistry.usable(someone, "opprobe run"), "an op's command was offered to a player who isn't one");
					check(ActionMenuRegistry.usable(someone, "actionmenuprobe top"), "a word nothing knows was taken for an op's and left off");
					check(ActionMenuRegistry.usable(someone, ""), "a key button was left off");
					check(ActionMenuRegistry.INSTANCE.commandButtons(someone).stream().noneMatch(b -> b.command().equals("actionmenuprobe op")),
						"the quick actions offered an op's button to a player who isn't one");

					server.getPlayerList().op(who);
					check(SettingsRegistry.isOp(someone), "the fake player didn't become an op, so this test proves nothing");
					check(ActionMenuRegistry.usable(someone, "actionmenuprobe op"), "an op's word was left off an op's menu");
					check(ActionMenuRegistry.usable(someone, "opprobe run"), "an op's command was left off an op's menu");
				} catch (AssertionError e) {
					complaint.set(e.getMessage());
				} finally {
					server.getPlayerList().deop(who);
				}
			});
			check(complaint.get() == null, complaint.get());
		});
	}

	private static void check(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}
}
