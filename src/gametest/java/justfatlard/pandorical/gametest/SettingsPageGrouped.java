package justfatlard.pandorical.gametest;

import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.client.settings.ClientSettings;
import justfatlard.pandorical.settings.SettingsRegistry;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Pandorical's own settings page reads as a list of topics: every client setting under a heading,
 * each heading folded to start with, a feature's on/off switch first under its own heading rather
 * than in a list of switches above them all, no two settings under one heading with one label, nor
 * the bars' and the text's beacon choices; every server setting
 * under a heading too; and a number that only matters with its switch on greyed while it is off.
 */
public final class SettingsPageGrouped implements FabricClientGameTest {

	/** Each feature's switch, and the heading it opens. */
	private static final Map<String, String> SWITCHES = Map.of(
		"dynamic_lights", "Dynamic lights",
		"effect_timers", "Effect timers",
		"dark_loading", "Dark loading screens",
		"chat_faces", "Faces in chat",
		"container_habits", "General",
		"rider_view_turns", "Riding and portals",
		"inventory_sounds", "Sounds");

	/** Each server number, and the switch it waits on. */
	private static final Map<String, String> WAITS_ON = Map.of(
		"sleepSpeed", "sleepSpeedsNight",
		"rainGrowthTicks", "rainGrowth",
		"unattendedKillPercent", "unattendedKillXp");

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, "pandorical", session -> {
			List<String> complaints = context.computeOnClient(client -> {
				List<String> out = new ArrayList<>();
				var group = ClientSettings.INSTANCE.groupOf("pandorical");
				if (group == null) {
					out.add("Pandorical declared no client settings");
					return out;
				}
				var items = group.items();
				if (!items.isEmpty() && !items.get(0).kind.equals("section")) {
					List<String> loose = new ArrayList<>();
					for (var item : items) {
						if (item.kind.equals("section")) break;
						loose.add(item.key);
					}
					out.add(loose.size() + " client settings stand above every heading: " + loose);
				}
				String section = null;
				boolean first = false;
				Map<String, String> labels = new HashMap<>();
				Map<String, String> byKey = new HashMap<>();
				for (var item : items) {
					if (item.kind.equals("section")) {
						section = item.label;
						first = true;
						if (!Boolean.parseBoolean(item.attrs.getOrDefault("collapsed", "false"))) out.add("the heading " + section + " starts open");
						continue;
					}
					if (item.marker()) continue;
					String heading = SWITCHES.get(item.key);
					if (heading != null && !(first && heading.equals(section))) {
						out.add(item.key + " is not the first setting under " + heading + " (it is under " + section + ")");
					}
					first = false;
					String twin = labels.put(section + "\n" + item.label, item.key);
					if (twin != null) out.add(twin + " and " + item.key + " are both labelled " + item.label + " under " + section);
					byKey.put(item.key, item.label);
				}
				// Two choices about beacons, a heading apart, read as one setting twice.
				if (java.util.Objects.equals(byKey.get("effect_timers_beacon_mode"), byKey.get("effect_timers_text_beacon"))) {
					out.add("the bars' and the text's beacon choices are both labelled " + byKey.get("effect_timers_beacon_mode"));
				}
				return out;
			});

			session.onServer(server -> {
				SettingsRegistry registry = PandoricalApi.settingsImpl();
				var player = session.player();
				for (SettingsRegistry.GroupImpl group : registry.groups()) {
					if (!group.modId.equals("pandorical") || group.kind != SettingsRegistry.Kind.SERVER) continue;
					List<String> loose = new ArrayList<>();
					for (SettingsRegistry.SettingImpl<?> setting : group.settings) {
						if (setting.sectionTitle() == null) loose.add(setting.label());
					}
					if (!loose.isEmpty()) complaints.add(loose.size() + " server settings stand above every heading: " + loose);
				}
				for (var wait : WAITS_ON.entrySet()) {
					@SuppressWarnings("unchecked")
					var on = (SettingsRegistry.SettingImpl<Boolean>) registry.find("pandorical", wait.getValue());
					var number = registry.find("pandorical", wait.getKey());
					boolean was = on.get(player);
					on.set(player, false);
					if (number.enabled(player)) complaints.add(wait.getKey() + " can be changed while " + wait.getValue() + " is off");
					on.set(player, true);
					if (!number.enabled(player)) complaints.add(wait.getKey() + " cannot be changed with " + wait.getValue() + " on");
					on.set(player, was);
				}
			});
			if (!complaints.isEmpty()) throw new AssertionError(String.join("; ", complaints));
			System.out.println("[pandorical-test] Pandorical's settings page is grouped");
		});
	}
}
