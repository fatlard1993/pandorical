package justfatlard.pandorical.gametest;

import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.client.settings.ClientSettings;
import justfatlard.pandorical.settings.ClientMods;
import justfatlard.pandorical.settings.SettingsRegistry;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;

import java.util.ArrayList;
import java.util.List;

/**
 * Every one of Pandorical's own client settings reaches the server's settings page, under the
 * heading the client put it under: a page that dropped the later half of a real mod's settings, or
 * stood them all above the first heading, would leave a player unable to find them on a server.
 */
public final class ClientSettingsReachServer implements FabricClientGameTest {

	/** One client setting, by key, and the heading it sits under on the client's own page. */
	private record Declared(String key, String section) {}

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, "pandorical", session -> {
			List<Declared> declared = context.computeOnClient(client -> {
				var group = ClientSettings.INSTANCE.groupOf("pandorical");
				if (group == null) throw new AssertionError("Pandorical declared no client settings");
				List<Declared> out = new ArrayList<>();
				String section = null;
				for (var item : group.items()) {
					if (item.kind.equals("section")) section = item.label;
					else if (!item.marker()) out.add(new Declared(item.key, section));
				}
				return out;
			});
			check(declared.size() > 64, "Pandorical declares only " + declared.size() + " client settings; the test means a real mod's worth");

			// The client's declaration arrives after the hello.
			java.util.concurrent.atomic.AtomicBoolean arrived = new java.util.concurrent.atomic.AtomicBoolean();
			for (int tick = 0; tick < 200 && !arrived.get(); tick++) {
				session.onServer(server -> arrived.set(!ClientMods.of(session.player()).isEmpty()));
				if (!arrived.get()) session.waitTicks(1);
			}
			check(arrived.get(), "the client never declared its mods to the server");
			session.waitTicks(10);

			List<String> missing = new ArrayList<>();
			List<String> misplaced = new ArrayList<>();
			session.onServer(server -> {
				SettingsRegistry registry = PandoricalApi.settingsImpl();
				for (Declared each : declared) {
					SettingsRegistry.SettingImpl<?> found = registry.find("pandorical", each.key());
					if (found == null || registry.groupIsServer(found) || !isClients(registry, found)) {
						missing.add(each.key());
						continue;
					}
					String under = found.sectionTitle();
					if (!java.util.Objects.equals(under, each.section())) {
						misplaced.add(each.key() + " (under " + under + ", not " + each.section() + ")");
					}
				}
			});
			check(missing.isEmpty(), missing.size() + " of Pandorical's " + declared.size()
				+ " client settings never reached the server's page: " + missing);
			check(misplaced.isEmpty(), misplaced.size() + " of Pandorical's client settings sit under the wrong heading on the server's page: " + misplaced);
			System.out.println("[pandorical-test] all " + declared.size() + " client settings reach the server's page");

			// Every heading opened at once, the most the page ever draws, still makes a screen the
			// client will take: one over its limits is not sent at all.
			session.onServer(server -> {
				server.getPlayerList().op(new net.minecraft.server.players.NameAndId(session.player().getGameProfile()));
				SettingsRegistry registry = PandoricalApi.settingsImpl();
				java.util.Set<String> flipped = flipped(registry, session.player());
				for (SettingsRegistry.GroupImpl group : registry.groups()) {
					if (!group.modId.equals("pandorical")) continue;
					for (Object item : group.items) {
						if (item instanceof SettingsRegistry.SectionMark mark && mark.collapsed()) flipped.add(mark.id());
					}
				}
				registry.open(session.player(), "pandorical", "settings");
			});
			session.waitTicks(20);
			Integer drawn = context.computeOnClient(client -> {
				if (!(client.gui.screen() instanceof justfatlard.pandorical.client.screen.PandoricalScreen screen)) return null;
				if (!screen.getScreenType().equals(SettingsRegistry.SCREEN_TYPE)) return null;
				for (var component : definition(screen).components()) {
					if (component.id().equals("about")) return component.children().size();
				}
				return null;
			});
			check(drawn != null, "with every heading asked open, Pandorical's settings page did not open");
			System.out.println("[pandorical-test] with every heading asked open, the settings pane holds " + drawn + " components");
			session.onServer(server -> flipped(PandoricalApi.settingsImpl(), session.player()).clear());
			context.runOnClient(client -> client.gui.setScreen(null));
		});
	}

	@SuppressWarnings("unchecked")
	private static java.util.Set<String> flipped(SettingsRegistry registry, net.minecraft.server.level.ServerPlayer player) {
		try {
			var field = SettingsRegistry.class.getDeclaredField("flipped");
			field.setAccessible(true);
			return ((java.util.Map<java.util.UUID, java.util.Set<String>>) field.get(registry))
				.computeIfAbsent(player.getUUID(), u -> java.util.concurrent.ConcurrentHashMap.newKeySet());
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("could not reach the page's folded sections", e);
		}
	}

	private static justfatlard.pandorical.protocol.OpenScreenS2C definition(justfatlard.pandorical.client.screen.PandoricalScreen screen) {
		try {
			var field = justfatlard.pandorical.client.screen.PandoricalScreen.class.getDeclaredField("screenDef");
			field.setAccessible(true);
			return (justfatlard.pandorical.protocol.OpenScreenS2C) field.get(screen);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("could not read the open screen", e);
		}
	}

	private static boolean isClients(SettingsRegistry registry, SettingsRegistry.SettingImpl<?> setting) {
		for (SettingsRegistry.GroupImpl group : registry.groups()) {
			if (group.kind == SettingsRegistry.Kind.CLIENT && group.settings.contains(setting)) return true;
		}
		return false;
	}

	private static void check(boolean ok, String complaint) {
		if (!ok) throw new AssertionError(complaint);
	}
}
