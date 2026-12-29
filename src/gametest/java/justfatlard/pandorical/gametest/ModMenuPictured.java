package justfatlard.pandorical.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import justfatlard.pandorical.api.NoticeApi;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.Trust;
import justfatlard.pandorical.brief.Brief;
import justfatlard.pandorical.changelog.Changelog;
import justfatlard.pandorical.settings.ClientMods;
import justfatlard.pandorical.trust.TrustBook;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.server.players.NameAndId;

import java.util.List;
import java.util.UUID;

/**
 * The docs' pictures of Pandorical's own screens: a mod's page, settings, the brief, the action menus,
 * the notice tray and trust. Only with {@code -Ppictures}, and worth looking at with real mods loaded
 * beside it ({@code -Ptest.addMods}), as {@code site/shots/take} runs it.
 */
public final class ModMenuPictured implements FabricClientGameTest {
	/** The mod whose page is pictured, when it is loaded. */
	private static final String SHOWN = "village-mail";

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Pictures.wanted()) return;
		try (TestSingleplayerContext world = Pictures.world(context, 1L)) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			Pictures.stage(context, server, Pictures.MORNING);
			server.waitFor(s -> PandoricalApi.isAvailable(connection.getServerPlayer()));
			server.waitFor(s -> !ClientMods.of(connection.getServerPlayer()).isEmpty());
			server.runCommand("gamemode creative @a");
			server.runOnServer(s -> s.getPlayerList().op(new NameAndId(connection.getServerPlayer().getGameProfile())));
			// The mods that ask on joining have asked by now, and are put away below.
			context.waitTicks(160);

			boolean beside = net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded(SHOWN);
			server.runOnServer(s -> PandoricalApi.settingsImpl().open(connection.getServerPlayer(), beside ? SHOWN : "pandorical", "readme"));
			shoot(context, connection, "mods-screen");
			server.runOnServer(s -> PandoricalApi.settingsImpl().open(connection.getServerPlayer(), "pandorical", "settings"));
			shoot(context, connection, "settings-page");
			server.runOnServer(s -> Brief.show(connection.getServerPlayer()));
			shoot(context, connection, "the-brief");

			server.runOnServer(s -> notices(connection));
			shoot(context, connection, "notices");
			server.runOnServer(s -> trust(connection));
			shoot(context, connection, "trust-page");

			context.runOnClient(client -> client.gui.setScreen(null));
			context.waitTicks(5);
			context.getInput().pressKey(InputConstants.KEY_J);
			shoot(context, connection, "action-menus");
			context.runOnClient(client -> client.gui.setScreen(null));
			context.waitTicks(10);
		}
	}

	private static void notices(TestServerConnection connection) {
		var player = connection.getServerPlayer();
		PandoricalApi.notices().withdrawAll(player, Brief.KIND);
		PandoricalApi.notices().withdrawAll(player, Changelog.KIND);
		String kind = "pandorical-gametest:pictured";
		PandoricalApi.notices().onChoice(kind, (who, notice, choice) -> {});
		PandoricalApi.notices().offer(player, new NoticeApi.Notice("here", kind, "minecraft:clock", "Still here?",
			List.of(new NoticeApi.Choice("yes", "minecraft:lime_dye", "Still here")), 0));
		PandoricalApi.notices().offer(player, new NoticeApi.Notice("teleport", kind, "minecraft:ender_pearl",
			"Juniper asks to teleport to you, from somewhere in the nether",
			List.of(new NoticeApi.Choice("yes", "minecraft:lime_dye", "Bring them"),
				new NoticeApi.Choice("no", "minecraft:barrier", "Leave them")), 30));
		PandoricalApi.notices().offer(player, new NoticeApi.Notice("post", kind, "minecraft:writable_book",
			"The village has post for you",
			List.of(new NoticeApi.Choice("read", "minecraft:paper", "Read it"),
				new NoticeApi.Choice("later", "minecraft:barrier", "Later")), 0));
		PandoricalApi.notices().open(player);
	}

	private static void trust(TestServerConnection connection) {
		var player = connection.getServerPlayer();
		TrustBook book = TrustBook.get(player.level().getServer());
		for (int i = 0; i < ServerDrawnPictured.NAMES.size(); i++) {
			book.remember(new UUID(ServerDrawnPictured.FACES[i], 0), ServerDrawnPictured.NAMES.get(i));
		}
		book.choose(book.byName("Oakley"), Trust.PVP, false);
		book.choose(book.byName("Wren"), Trust.FIRE, false);
		book.choose(book.byName("Wren"), Trust.EXPLOSIVES, false);
		book.choose(book.byName("Maple"), Trust.EXPLOSIVES, true);
		PandoricalApi.trust().open(player);
	}

	private static void shoot(ClientGameTestContext context, TestServerConnection connection, String name) {
		connection.waitForClientboundPackets();
		context.waitFor(client -> client.gui.screen() != null);
		context.waitTicks(10);
		Pictures.shootScreen(context, connection, name);
	}
}
