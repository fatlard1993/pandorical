package justfatlard.pandorical.gametest;

import justfatlard.pandorical.client.listing.ListedPlayers;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.TextColor;
import net.minecraft.util.ARGB;

import java.util.ArrayList;
import java.util.List;

/**
 * The player list on Tab, on a server that does not check accounts with Mojang, as one dressing its
 * own players does not: every face drawn all the same, a name with no team in the player's colour
 * from their UUID, as the locator bar has it, and a team's colour kept.
 */
public final class PlayerListShowsFaces implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			world.getConnection().waitForChunksRender();
			List<String> wrong = new ArrayList<>();
			context.runOnClient(client -> offline(client.getConnection()));
			// A list objective shows the list in a world of one.
			server.runCommand("scoreboard objectives add listed dummy");
			server.runCommand("scoreboard objectives setdisplay list listed");

			// The list is part of the HUD: a test before this one may have left it hidden.
			boolean wasHidden = context.computeOnClient(client -> client.gui.hud.isHidden());
			if (wasHidden) {
				System.out.println("[pandorical-test] player list: the HUD was left hidden; shown again");
				context.runOnClient(client -> client.gui.hud.toggle());
			}
			int before = context.computeOnClient(client -> ListedPlayers.faces());
			context.getInput().holdKey(options -> options.keyPlayerList);
			int after = before;
			for (int waited = 0; waited < 40 && after <= before; waited++) {
				context.waitTicks(1);
				after = context.computeOnClient(client -> ListedPlayers.faces());
			}
			context.getInput().releaseKey(options -> options.keyPlayerList);
			if (after <= before) wrong.add("the player list drew no faces on a server that does not check accounts");

			int expected = context.computeOnClient(client -> ARGB.setBrightness(ARGB.color(255, client.player.getUUID().hashCode()), 0.9F) & 0xFFFFFF);
			int plain = color(context);
			if (plain != expected) wrong.add("a name with no team is listed in " + Integer.toHexString(plain) + ", not the player's own " + Integer.toHexString(expected));

			server.runCommand("team add listed_red");
			server.runCommand("team modify listed_red color red");
			server.runCommand("team join listed_red @a");
			context.waitTicks(5);
			int team = color(context);
			if (team != 0xFF5555) wrong.add("a name on a red team is listed in " + Integer.toHexString(team) + ", not red");
			server.runCommand("team remove listed_red");
			server.runCommand("scoreboard objectives remove listed");
			if (!wrong.isEmpty()) throw new AssertionError(String.join("; ", wrong));
		}
		System.out.println("[pandorical-test] player list shows faces passed");
	}

	/** The colour the list gives the player's own name: its first coloured part, or white. */
	private static int color(ClientGameTestContext context) {
		return context.computeOnClient(client -> {
			var info = client.getConnection().getPlayerInfo(client.player.getUUID());
			var name = client.gui.hud.getTabList().getNameForDisplay(info);
			Integer color = ListedPlayers.colorIn(name);
			return color != null ? color : 0xFFFFFF;
		});
	}

	/** The connection as one to a server that does not check accounts. */
	private static void offline(ClientPacketListener listener) {
		try {
			var field = ClientPacketListener.class.getDeclaredField("onlineMode");
			field.setAccessible(true);
			field.setBoolean(listener, false);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("cannot mark the connection offline", e);
		}
		if (listener.onlineMode()) throw new AssertionError("the connection still says it checks accounts");
	}
}
