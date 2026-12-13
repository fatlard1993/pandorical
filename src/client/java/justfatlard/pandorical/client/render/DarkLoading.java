package justfatlard.pandorical.client.render;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;
import justfatlard.pandorical.Pandorical;
import justfatlard.pandorical.client.settings.ClientPrefs;
import justfatlard.pandorical.client.api.ClientSettingsApi;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Loading in the dark: the Mojang splash in colours the player picks, and the screens shown while
 * joining, loading or saving a world on the same background instead of the panorama. A portal's
 * own background stays.
 *
 * <p>The defaults are Dark Loading Screen's, which this replaces, so a player coming from it sees
 * what they are used to; their colours from it are taken over once.
 */
public final class DarkLoading {
    private DarkLoading() {}

    private static final String KEY = "dark_loading";
    private static final String TAKEN = "dark_loading_taken";
    private static Boolean on;

    public static final Colour BACKGROUND = new Colour("dark_loading_background", 0xFF14181C);
    public static final Colour BAR = new Colour("dark_loading_bar", 0xFFE22837);
    public static final Colour BAR_BACKGROUND = new Colour("dark_loading_bar_background", 0xFF14181C);
    public static final Colour BORDER = new Colour("dark_loading_border", 0xFF303336);
    public static final Colour LOGO = new Colour("dark_loading_logo", 0xFFFFFFFF);

    public static void register() {
        takeDarkLoadingScreenSettings();
    }

    /** On Pandorical's page, in a section of their own with the switch at its top. */
    public static void settings(ClientSettingsApi.Group group) {
        group.section("Dark loading screens", "The colours of the splash; the world screens share its background", true)
            .toggle(KEY, "Dark loading screens",
                "The Mojang splash and the screens shown while joining, loading or saving a world in the colours below, instead of red or the panorama",
                DarkLoading::on, DarkLoading::set)
            .defaultsTo(false)
            .color(BACKGROUND.key, "Background", "", false, BACKGROUND::get, BACKGROUND::set)
            .defaultsTo(BACKGROUND.fallback).enabledWhen(DarkLoading::on)
            .color(BAR.key, "Progress bar", "", false, BAR::get, BAR::set)
            .defaultsTo(BAR.fallback).enabledWhen(DarkLoading::on)
            .color(BAR_BACKGROUND.key, "Behind the bar", "The part of the bar not yet filled", false, BAR_BACKGROUND::get, BAR_BACKGROUND::set)
            .defaultsTo(BAR_BACKGROUND.fallback).enabledWhen(DarkLoading::on)
            .color(BORDER.key, "Bar border", "", false, BORDER::get, BORDER::set)
            .defaultsTo(BORDER.fallback).enabledWhen(DarkLoading::on)
            .color(LOGO.key, "Logo", "", false, LOGO::get, LOGO::set)
            .defaultsTo(LOGO.fallback).enabledWhen(DarkLoading::on);
    }

    public static boolean on() {
        if (on == null) on = ClientPrefs.getBoolean(KEY, false);
        return on;
    }

    private static void set(boolean value) {
        on = value;
        ClientPrefs.set(KEY, value);
    }

    /**
     * Dark Loading Screen's colours, once: whoever ran it wanted their loading dark, so this also
     * turns the setting on. Its fade durations have no counterpart here and are left behind.
     */
    private static void takeDarkLoadingScreenSettings() {
        if (ClientPrefs.getBoolean(TAKEN, false)) return;
        Path file = FabricLoader.getInstance().getConfigDir().resolve("dark-loading-screen.json");
        if (Files.exists(file)) {
            try (Reader reader = Files.newBufferedReader(file)) {
                JsonObject config = JsonParser.parseReader(reader).getAsJsonObject();
                take(config, "background", BACKGROUND::set);
                take(config, "bar", BAR::set);
                take(config, "barBackground", BAR_BACKGROUND::set);
                take(config, "border", BORDER::set);
                take(config, "logo", LOGO::set);
                set(true);
                Pandorical.LOGGER.info("[pandorical] dark loading screens took their colours from {}", file.getFileName());
            } catch (IOException | RuntimeException e) {
                Pandorical.LOGGER.warn("[pandorical] could not read {}; dark loading screens keep their own colours", file.getFileName(), e);
            }
        }
        ClientPrefs.set(TAKEN, true);
    }

    /** Its colours are six hex digits of RGB; one that does not parse is left at the default. */
    private static void take(JsonObject config, String name, Consumer<Integer> into) {
        JsonElement value = config.get(name);
        if (value == null || !value.isJsonPrimitive()) return;
        try {
            into.accept(0xFF000000 | Integer.parseInt(value.getAsString().trim(), 16));
        } catch (NumberFormatException ignored) {
        }
    }

    /** One opaque colour, read from the preferences file once and kept, since the splash asks every frame. */
    public static final class Colour {
        final String key;
        final int fallback;
        private Integer value;

        private Colour(String key, int fallback) {
            this.key = key;
            this.fallback = fallback;
        }

        public int get() {
            if (value == null) {
                try {
                    value = 0xFF000000 | Integer.parseInt(ClientPrefs.get(key, Integer.toHexString(fallback & 0xFFFFFF)), 16);
                } catch (NumberFormatException e) {
                    value = fallback;
                }
            }
            return value;
        }

        void set(int next) {
            value = 0xFF000000 | next;
            ClientPrefs.set(key, String.format("%06x", next & 0xFFFFFF));
        }
    }
}
