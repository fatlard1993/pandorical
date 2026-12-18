package justfatlard.pandorical.gametest;

import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.client.screen.PandoricalScreen;
import justfatlard.pandorical.client.settings.ViewportReporter;
import justfatlard.pandorical.protocol.ComponentDef;
import justfatlard.pandorical.protocol.OpenScreenS2C;
import justfatlard.pandorical.settings.ClientMods;
import justfatlard.pandorical.settings.SettingsRegistry;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.Minecraft;

import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Pandorical's own settings page, as an op sees it on a server, top to bottom: the player's, the
 * client's and the server's settings, shot a screenful at a time, and with a section of each opened,
 * into the run folder only.
 */
public final class SettingsPagePictured implements FabricClientGameTest {
	/** Pixels per line of the page, which scrolls a line at a time. */
	private static final int LINE = 10;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Pictures.wanted()) return;
		int scale = context.computeOnClient(client -> client.options.guiScale().get());
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.waitFor(s -> PandoricalApi.isAvailable(connection.getServerPlayer()));
			server.waitFor(s -> !ClientMods.of(connection.getServerPlayer()).isEmpty());
			// As an op, so the server's own settings are on the page too.
			server.runOnServer(s -> s.getPlayerList().op(new net.minecraft.server.players.NameAndId(connection.getServerPlayer().getGameProfile())));
			check(server.computeOnServer(s -> SettingsRegistry.isOp(connection.getServerPlayer())),
				"the player is not an op, so the page would hide the server's settings");
			// The largest page the screen allows, so each picture holds as much of it as it can.
			context.runOnClient(client -> {
				client.options.guiScale().set(2);
				client.resizeGui();
				ViewportReporter.send(client);
			});
			context.waitTicks(10);

			int shots = pages(context, server, connection, "settings-page");
			System.out.println("[pandorical-test] the settings page took " + shots + " pictures");

			opened(context, server, connection, SettingsRegistry.Kind.CLIENT, "Dynamic lights", "settings-page-opened");
			opened(context, server, connection, SettingsRegistry.Kind.SERVER, "Sleeping", "settings-page-opened-server");
			context.runOnClient(client -> client.gui.setScreen(null));
			context.waitTicks(5);
		} finally {
			context.runOnClient(client -> {
				client.options.guiScale().set(scale);
				client.resizeGui();
			});
		}
	}

	/** One section opened, by its title, and pictured from its heading down. */
	private static void opened(ClientGameTestContext context, TestServerContext server, TestServerConnection connection,
			SettingsRegistry.Kind kind, String title, String name) {
		String opened = server.computeOnServer(s -> unfold(connection.getServerPlayer(), kind, title));
		if (opened == null) return;
		open(context, server, connection, 0);
		Integer at = context.computeOnClient(client -> yOf(client, "sectitle:" + opened));
		if (at == null) return;
		open(context, server, connection, Math.max(0, at / LINE - 1));
		take(context, connection, name);
	}

	/** The page from the top, a screenful a picture, overlapping by a line or two. */
	private static int pages(ClientGameTestContext context, TestServerContext server, TestServerConnection connection, String name) {
		int offset = 0;
		for (int shot = 1; shot <= 60; shot++) {
			open(context, server, connection, offset);
			int[] pane = context.computeOnClient(SettingsPagePictured::pane);
			check(pane != null, "the settings page has no scrolling pane");
			take(context, connection, name + String.format("-%02d", shot));
			int total = pane[0], visible = pane[1];
			if (offset + visible >= total) return shot;
			offset = Math.min(offset + visible - 2, total - visible);
		}
		return 60;
	}

	@SuppressWarnings("unchecked")
	private static void open(ClientGameTestContext context, TestServerContext server, TestServerConnection connection, int offset) {
		server.runOnServer(s -> {
			var player = connection.getServerPlayer();
			SettingsRegistry registry = PandoricalApi.settingsImpl();
			((Map<UUID, Integer>) field(registry, "paneScroll")).put(player.getUUID(), offset);
			registry.open(player, "pandorical", "settings");
		});
		context.waitFor(client -> client.gui.screen() instanceof PandoricalScreen);
		context.waitTicks(10);
	}

	/** Flip a section of Pandorical's open, by its title; its id, or null with none such. */
	@SuppressWarnings("unchecked")
	private static String unfold(net.minecraft.server.level.ServerPlayer player, SettingsRegistry.Kind kind, String title) {
		SettingsRegistry registry = PandoricalApi.settingsImpl();
		for (SettingsRegistry.GroupImpl group : registry.groups()) {
			if (!group.modId.equals("pandorical") || group.kind != kind) continue;
			for (Object item : group.items) {
				if (item instanceof SettingsRegistry.SectionMark mark && mark.title().equals(title)) {
					if (mark.collapsed()) {
						((Map<UUID, Set<String>>) field(registry, "flipped"))
							.computeIfAbsent(player.getUUID(), u -> java.util.concurrent.ConcurrentHashMap.newKeySet()).add(mark.id());
					}
					return mark.id();
				}
			}
		}
		return null;
	}

	/** The pane's lines in all and on screen at once. */
	private static int[] pane(Minecraft client) {
		ComponentDef about = find(client, "about");
		if (about == null) return null;
		return new int[] {Integer.parseInt(about.props().get("total_items")), Integer.parseInt(about.props().get("visible_items"))};
	}

	private static Integer yOf(Minecraft client, String id) {
		ComponentDef about = find(client, "about");
		if (about == null) return null;
		for (ComponentDef child : about.children()) {
			if (child.id().equals(id)) return child.y();
		}
		return null;
	}

	private static ComponentDef find(Minecraft client, String id) {
		if (!(client.gui.screen() instanceof PandoricalScreen screen)) return null;
		OpenScreenS2C def = (OpenScreenS2C) field(screen, "screenDef");
		for (ComponentDef component : def.components()) {
			if (component.id().equals(id)) return component;
		}
		return null;
	}

	private static Object field(Object owner, String name) {
		for (Class<?> type = owner.getClass(); type != null; type = type.getSuperclass()) {
			try {
				var field = type.getDeclaredField(name);
				field.setAccessible(true);
				return field.get(owner);
			} catch (NoSuchFieldException e) {
				// Declared further up.
			} catch (ReflectiveOperationException e) {
				throw new AssertionError("could not read " + name + " on " + owner.getClass().getSimpleName(), e);
			}
		}
		throw new AssertionError("no field " + name + " on " + owner.getClass().getSimpleName());
	}

	private static void check(boolean ok, String complaint) {
		if (!ok) throw new AssertionError(complaint);
	}

	/** Settled and taken, but left in the run folder: for looking over a change, not for the readme. */
	private static Path take(ClientGameTestContext context, TestServerConnection connection, String name) {
		Pictures.settle(context, connection);
		context.runOnClient(client -> client.gui.hud.getChat().clearMessages(false));
		context.waitTick();
		return context.takeScreenshot(TestScreenshotOptions.of(name).withSize(Pictures.WIDTH, Pictures.HEIGHT).disableCounterPrefix());
	}
}
