package justfatlard.pandorical.gametest;

import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.SettingsApi;
import justfatlard.pandorical.api.config.ConfigFile;
import justfatlard.pandorical.api.config.Range;
import justfatlard.pandorical.api.config.Section;
import justfatlard.pandorical.client.settings.ClientSettings;
import justfatlard.pandorical.settings.SettingsRegistry;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/**
 * The kinds of setting beyond toggle, choice and number, through the command, a config file and a
 * client's own declaration: a decimal snaps to its step, a check refuses what it should, a list
 * edits entry by entry, a reset puts the default back, and a setting that waits on another refuses
 * changes until it is allowed them.
 */
public final class SettingsVocabulary implements FabricClientGameTest {
	private static final String MOD = "pandorical-vocab";
	private static final String CLIENT_MOD = "pandorical-vocab-client";

	static final SettingsApi.Setting<Double> VOLUME;
	static final SettingsApi.Setting<String> GREETING;
	static final SettingsApi.Setting<Integer> TINT;
	static final SettingsApi.Setting<List<String>> NAMES;
	static final SettingsApi.Setting<Boolean> MASTER;
	static final SettingsApi.Setting<Integer> LEVEL;

	public static final class VocabConfig {
		@Section("Speed")
		@Range(min = 0, max = 5, step = 0.5)
		public double speed = 1;
		public boolean loud = false;
		public List<String> words = new ArrayList<>(List.of("one"));
	}

	static final ConfigFile<VocabConfig> CONFIG;
	private static final AtomicReference<Double> ZOOM = new AtomicReference<>(0.25);

	static {
		SettingsApi.Group group = PandoricalApi.settings().group(MOD, "Vocabulary");
		VOLUME = group.section("Sound").decimal("volume", "Volume", 0, 1, 0.05, 0.5).requiresRestart();
		GREETING = group.note("Words").text("greeting", "Greeting", 12, "hi")
			.check(text -> text.contains("!") ? "No shouting" : null);
		TINT = group.color("tint", "Tint", false, 0x336699);
		NAMES = group.strings("names", "Names", 8, List.of("a"))
			.check(list -> new HashSet<>(list).size() < list.size() ? "Each name once" : null);
		MASTER = group.toggle("master", "Master", false);
		LEVEL = group.number("level", "Level", 0, 10, 1, 3).enabledWhen(MASTER, true);
		CONFIG = PandoricalApi.config(MOD + "-config", "Vocabulary config", VocabConfig.class);
		ClientSettings.INSTANCE.group(CLIENT_MOD, "Vocabulary client")
			.section("View", "How far to look", false)
			.decimal("zoom", "Zoom", "", 0, 1, 0.05, ZOOM::get, ZOOM::set)
			.defaultsTo(0.25)
			.check((Double v) -> v > 0.9 ? "Too close" : null);
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, "pandorical", session -> {
			AtomicReference<Object> read = new AtomicReference<>();
			java.util.function.Function<SettingsApi.Setting<?>, Object> value = setting -> {
				session.onServer(server -> read.set(setting.get(session.player())));
				return read.get();
			};

			session.command("pandorical settings " + MOD + " volume 0.53");
			check(Double.valueOf(0.55).equals(value.apply(VOLUME)), "a decimal did not snap to its step: " + value.apply(VOLUME));

			session.command("pandorical settings " + MOD + " greeting hey!");
			check("hi".equals(value.apply(GREETING)), "a check let a refused value in: " + value.apply(GREETING));
			session.command("pandorical settings " + MOD + " greeting thirteen-long");
			check("hi".equals(value.apply(GREETING)), "text past its length was stored: " + value.apply(GREETING));
			session.command("pandorical settings " + MOD + " greeting hello");
			check("hello".equals(value.apply(GREETING)), "good text was not stored: " + value.apply(GREETING));

			session.command("pandorical settings " + MOD + " tint #ff0000");
			check(Integer.valueOf(0xFFFF0000).equals(value.apply(TINT)), "a colour did not read as opaque red: " + value.apply(TINT));

			session.command("pandorical settings " + MOD + " names add bob");
			check(List.of("a", "bob").equals(value.apply(NAMES)), "add did not add: " + value.apply(NAMES));
			session.command("pandorical settings " + MOD + " names add bob");
			check(List.of("a", "bob").equals(value.apply(NAMES)), "a check let a duplicate in: " + value.apply(NAMES));
			session.command("pandorical settings " + MOD + " names remove a");
			check(List.of("bob").equals(value.apply(NAMES)), "remove did not remove: " + value.apply(NAMES));
			session.command("pandorical settings " + MOD + " names clear");
			check(List.of().equals(value.apply(NAMES)), "clear did not clear: " + value.apply(NAMES));

			session.command("pandorical settings " + MOD + " level 7");
			check(Integer.valueOf(3).equals(value.apply(LEVEL)), "a setting waiting on another was changed: " + value.apply(LEVEL));
			session.command("pandorical settings " + MOD + " master on");
			session.command("pandorical settings " + MOD + " level 7");
			check(Integer.valueOf(7).equals(value.apply(LEVEL)), "a setting allowed to change did not: " + value.apply(LEVEL));

			session.command("pandorical settings reset " + MOD + " volume");
			check(Double.valueOf(0.5).equals(value.apply(VOLUME)), "reset did not put the default back: " + value.apply(VOLUME));
			session.command("pandorical settings reset " + MOD);
			check("hi".equals(value.apply(GREETING)) && List.of("a").equals(value.apply(NAMES)) && Boolean.FALSE.equals(value.apply(MASTER)),
				"resetting a mod left a setting changed");

			// The config file: a server setting, so set as the console, written through to the file.
			session.onServer(server -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),
				"pandorical settings " + MOD + "-config speed 2.6"));
			check(CONFIG.get().speed == 2.5, "the config field did not take the snapped value: " + CONFIG.get().speed);
			String written;
			try {
				written = Files.readString(CONFIG.path());
			} catch (java.io.IOException e) {
				throw new AssertionError("the config file was not written", e);
			}
			check(written.contains("\"speed\": 2.5"), "the file does not hold the change: " + written);
			session.onServer(server -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),
				"pandorical settings " + MOD + "-config words add two"));
			check(List.of("one", "two").equals(CONFIG.get().words), "the config list did not grow: " + CONFIG.get().words);

			// A client's own declaration: registered with its kind, its section and its default.
			SettingsRegistry registry = PandoricalApi.settingsImpl();
			check(registry.find(CLIENT_MOD, "zoom") != null, "the client's decimal was not registered on the server");
			boolean sectioned = registry.groups().stream().anyMatch(group -> group.modId.equals(CLIENT_MOD)
				&& group.items.stream().anyMatch(item -> item instanceof SettingsRegistry.SectionMark));
			check(sectioned, "the client's section did not reach the server's page");
			session.command("pandorical settings " + CLIENT_MOD + " zoom 0.5");
			session.waitTicks(10);
			check(ZOOM.get() == 0.5, "the client did not take a value the server sent: " + ZOOM.get());
			session.command("pandorical settings " + CLIENT_MOD + " zoom 0.95");
			session.waitTicks(10);
			check(ZOOM.get() == 0.5, "the client's check let a refused value in: " + ZOOM.get());
			check(Double.valueOf(0.5).equals(value.apply(registry.find(CLIENT_MOD, "zoom"))),
				"the server still shows the value the client refused: " + value.apply(registry.find(CLIENT_MOD, "zoom")));
			session.command("pandorical settings reset " + CLIENT_MOD + " zoom");
			session.waitTicks(10);
			check(ZOOM.get() == 0.25, "reset did not send the client its default: " + ZOOM.get());
			System.out.println("[pandorical-test] settings vocabulary passed");
		});
	}

	private static void check(boolean ok, String complaint) {
		if (!ok) throw new AssertionError(complaint);
	}
}
