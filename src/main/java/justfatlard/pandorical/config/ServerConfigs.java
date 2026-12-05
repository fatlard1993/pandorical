package justfatlard.pandorical.config;

import justfatlard.pandorical.api.SettingsApi;
import justfatlard.pandorical.api.config.ConfigFile;
import net.fabricmc.loader.api.FabricLoader;

import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** A server config as the mod's server settings: one value for everyone, ops only, the file the record. */
public final class ServerConfigs {
	private ServerConfigs() {}

	public static <T> ConfigFile<T> bind(SettingsApi settings, String modId, String modName, Class<T> type) {
		ConfigFile<T> file = ConfigFile.open(FabricLoader.getInstance().getConfigDir().resolve(modId + ".json"), type);
		SettingsApi.Group group = settings.serverGroup(modId, modName);
		ConfigBinding.bind(file, new ConfigBinding.Sink() {
			private <V> void finish(SettingsApi.Setting<V> setting, ConfigBinding.Key key, Supplier<V> get, Consumer<V> set) {
				setting.backedBy(player -> get.get(), (player, value) -> set.accept(value));
				if (!key.description().isEmpty()) setting.describe(key.description());
				if (key.restart()) setting.requiresRestart();
			}

			@Override public void section(String title, String description, boolean collapsed) {
				group.section(title, description, collapsed);
			}

			@Override public void note(String text) {
				group.note(text);
			}

			@Override public void toggle(ConfigBinding.Key key, boolean fallback, Supplier<Boolean> get, Consumer<Boolean> set) {
				finish(group.toggle(key.key(), key.label(), fallback), key, get, set);
			}

			@Override public void number(ConfigBinding.Key key, int min, int max, int step, int fallback, Supplier<Integer> get, Consumer<Integer> set) {
				finish(group.number(key.key(), key.label(), min, max, step, fallback), key, get, set);
			}

			@Override public void decimal(ConfigBinding.Key key, double min, double max, double step, double fallback, Supplier<Double> get, Consumer<Double> set) {
				finish(group.decimal(key.key(), key.label(), min, max, step, fallback), key, get, set);
			}

			@Override public void text(ConfigBinding.Key key, int maxLength, String fallback, Supplier<String> get, Consumer<String> set) {
				finish(group.text(key.key(), key.label(), maxLength, fallback), key, get, set);
			}

			@Override public void color(ConfigBinding.Key key, boolean alpha, int fallback, Supplier<Integer> get, Consumer<Integer> set) {
				finish(group.color(key.key(), key.label(), alpha, fallback), key, get, set);
			}

			@Override public void choice(ConfigBinding.Key key, Map<String, String> options, String fallback, Supplier<String> get, Consumer<String> set) {
				finish(group.choice(key.key(), key.label(), options, fallback), key, get, set);
			}

			@Override public void strings(ConfigBinding.Key key, int maxLength, List<String> fallback, Supplier<List<String>> get, Consumer<List<String>> set) {
				finish(group.strings(key.key(), key.label(), maxLength, fallback), key, get, set);
			}
		});
		return file;
	}
}
