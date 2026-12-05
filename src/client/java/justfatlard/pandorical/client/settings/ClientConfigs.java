package justfatlard.pandorical.client.settings;

import justfatlard.pandorical.api.config.ConfigFile;
import justfatlard.pandorical.client.api.ClientSettingsApi;
import justfatlard.pandorical.config.ConfigBinding;
import net.fabricmc.loader.api.FabricLoader;

import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** A client config as the mod's client settings, on the title screen's page and on a server's. */
public final class ClientConfigs {
	private ClientConfigs() {}

	public static <T> ConfigFile<T> bind(String modId, String modName, Class<T> type) {
		ConfigFile<T> file = ConfigFile.open(FabricLoader.getInstance().getConfigDir().resolve(modId + ".json"), type);
		ClientSettingsApi.Group group = ClientSettings.INSTANCE.group(modId, modName);
		ConfigBinding.bind(file, new ConfigBinding.Sink() {
			private void finish(ConfigBinding.Key key, Object fallback) {
				group.defaultsTo(fallback);
				if (key.restart()) group.restart();
			}

			@Override public void section(String title, String description, boolean collapsed) {
				group.section(title, description, collapsed);
			}

			@Override public void note(String text) {
				group.note(text);
			}

			@Override public void toggle(ConfigBinding.Key key, boolean fallback, Supplier<Boolean> get, Consumer<Boolean> set) {
				group.toggle(key.key(), key.label(), key.description(), get, set);
				finish(key, fallback);
			}

			@Override public void number(ConfigBinding.Key key, int min, int max, int step, int fallback, Supplier<Integer> get, Consumer<Integer> set) {
				group.number(key.key(), key.label(), key.description(), min, max, step, get, set);
				finish(key, fallback);
			}

			@Override public void decimal(ConfigBinding.Key key, double min, double max, double step, double fallback, Supplier<Double> get, Consumer<Double> set) {
				group.decimal(key.key(), key.label(), key.description(), min, max, step, get, set);
				finish(key, fallback);
			}

			@Override public void text(ConfigBinding.Key key, int maxLength, String fallback, Supplier<String> get, Consumer<String> set) {
				group.text(key.key(), key.label(), key.description(), maxLength, get, set);
				finish(key, fallback);
			}

			@Override public void color(ConfigBinding.Key key, boolean alpha, int fallback, Supplier<Integer> get, Consumer<Integer> set) {
				group.color(key.key(), key.label(), key.description(), alpha, get, set);
				finish(key, fallback);
			}

			@Override public void choice(ConfigBinding.Key key, Map<String, String> options, String fallback, Supplier<String> get, Consumer<String> set) {
				group.choice(key.key(), key.label(), key.description(), options, get, set);
				finish(key, fallback);
			}

			@Override public void strings(ConfigBinding.Key key, int maxLength, List<String> fallback, Supplier<List<String>> get, Consumer<List<String>> set) {
				group.strings(key.key(), key.label(), key.description(), maxLength, get, set);
				finish(key, fallback);
			}
		});
		// A change from either page is a change the server's copy should hear about.
		file.onChange(ClientSettings.INSTANCE::changed);
		return file;
	}
}
