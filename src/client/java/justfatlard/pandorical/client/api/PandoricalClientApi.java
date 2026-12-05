package justfatlard.pandorical.client.api;

import justfatlard.pandorical.client.settings.ClientSettings;

/** Pandorical's API for client-side mods. */
public final class PandoricalClientApi {
    private PandoricalClientApi() {}

    public static ClientSettingsApi settings() {
        return ClientSettings.INSTANCE;
    }

    /**
     * A client config kept in {@code config/<modId>.json} and shown as the mod's settings: on the
     * title screen's mods list and on a Pandorical server's mods screen. Declare once at client
     * init; read the live values with {@link justfatlard.pandorical.api.config.ConfigFile#get()}.
     * Fields are read as {@link justfatlard.pandorical.api.config.ConfigFile} describes.
     */
    public static <T> justfatlard.pandorical.api.config.ConfigFile<T> config(String modId, String modName, Class<T> type) {
        return justfatlard.pandorical.client.settings.ClientConfigs.bind(modId, modName, type);
    }
}
