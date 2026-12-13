package justfatlard.pandorical.settings;

import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.SettingsApi;
import justfatlard.pandorical.protocol.ClientSettingS2C;
import justfatlard.pandorical.protocol.ClientSettingsC2S;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;

/**
 * The mods a player's own client declared. Their values live on the client: every change is sent
 * back to it, and the copy here only feeds the screen.
 */
public final class ClientMods {
    private ClientMods() {}

    private static final Map<UUID, List<ClientSettingsC2S.Mod>> byPlayer = new ConcurrentHashMap<>();
    private static final Map<UUID, List<justfatlard.pandorical.protocol.ClientModFilesC2S.Entry>> filesByPlayer =
        new ConcurrentHashMap<>();
    private static final Map<UUID, Map<String, String>> values = new ConcurrentHashMap<>();

    /**
     * A registered setting lasts the server's life, so what clients may add to it is capped:
     * {@link #MOST_REGISTERED} in all, and per mod enough for a real one. Pandorical alone declares
     * over a hundred client settings, so 64 cut off everything past its first screens. Headings
     * and notes are counted apart, so a well laid out page costs none of its settings.
     */
    private static final int MOST_MODS = 256;
    private static final int MOST_SETTINGS_PER_MOD = 256;
    private static final int MOST_MARKS_PER_MOD = 64;
    private static final int MOST_REGISTERED = 1024;
    private static final Pattern MOD_ID = Pattern.compile("[a-z][a-z0-9_-]{1,63}");
    private static final Pattern KEY = Pattern.compile("[A-Za-z0-9_.-]{1,64}");
    private static final AtomicInteger registered = new AtomicInteger();

    /** The jars in this player's mods folder, switched on and off, or empty if they never said. */
    public static List<justfatlard.pandorical.protocol.ClientModFilesC2S.Entry> filesOf(ServerPlayer player) {
        return filesByPlayer.getOrDefault(player.getUUID(), List.of());
    }

    private static final Map<UUID, Map<String, justfatlard.pandorical.protocol.ClientModAboutC2S.About>> aboutByPlayer =
        new ConcurrentHashMap<>();

    /** What one of the player's own mods says about itself, as their client reported it, or null. */
    public static justfatlard.pandorical.protocol.ClientModAboutC2S.About aboutOf(ServerPlayer player, String id) {
        return aboutByPlayer.getOrDefault(player.getUUID(), Map.of()).get(id);
    }

    private static final Map<UUID, java.util.Set<String>> configurableByPlayer = new ConcurrentHashMap<>();

    /** Whether one of the player's own mods has a config screen their client can open. */
    public static boolean configurable(ServerPlayer player, String id) {
        return configurableByPlayer.getOrDefault(player.getUUID(), java.util.Set.of()).contains(id);
    }

    public static void declareConfigurable(ServerPlayer player, justfatlard.pandorical.protocol.ClientConfigurableC2S payload) {
        java.util.Set<String> mine = new java.util.HashSet<>();
        for (String id : payload.mods()) {
            if (mine.size() >= MOST_MODS) break;
            if (MOD_ID.matcher(id).matches()) mine.add(id);
        }
        configurableByPlayer.put(player.getUUID(), java.util.Set.copyOf(mine));
    }

    public static void declareAbout(ServerPlayer player, justfatlard.pandorical.protocol.ClientModAboutC2S payload) {
        Map<String, justfatlard.pandorical.protocol.ClientModAboutC2S.About> mine = new java.util.HashMap<>();
        for (var about : payload.mods()) {
            if (mine.size() >= MOST_MODS) break;
            if (MOD_ID.matcher(about.id()).matches()) mine.put(about.id(), about);
        }
        aboutByPlayer.put(player.getUUID(), Map.copyOf(mine));
    }

    public static void declareFiles(ServerPlayer player,
            justfatlard.pandorical.protocol.ClientModFilesC2S payload) {
        filesByPlayer.put(player.getUUID(), List.copyOf(payload.entries()));
        ClientVersions.reported(player, payload.entries());
    }

    public static void declare(ServerPlayer player, ClientSettingsC2S payload) {
        declare(player, payload.mods());
    }

    /**
     * Page markers already added to a group, so a client declaring again does not add them twice:
     * by mod:key, each section's mark, so the settings after it are placed under it, and a note's
     * empty.
     */
    private static final Map<String, java.util.Optional<SettingsRegistry.SectionMark>> marked = new ConcurrentHashMap<>();

    /** Whether each of this player's client settings may be changed now, by mod:key; absent is yes. */
    private static final Map<UUID, Map<String, Boolean>> enabledByPlayer = new ConcurrentHashMap<>();

    public static void declare(ServerPlayer player, List<ClientSettingsC2S.Mod> declared) {
        List<ClientSettingsC2S.Mod> mods = declared.stream()
            .filter(mod -> MOD_ID.matcher(mod.id()).matches())
            .limit(MOST_MODS)
            .toList();
        byPlayer.put(player.getUUID(), mods);
        Map<String, String> mine = values.computeIfAbsent(player.getUUID(), id -> new ConcurrentHashMap<>());
        SettingsRegistry registry = PandoricalApi.settingsImpl();
        boolean enablingMoved = false;
        for (ClientSettingsC2S.Mod mod : mods) {
            int settings = 0;
            int marks = 0;
            // The heading the client's page has open, so what follows it lands under it here too.
            SettingsRegistry.SectionMark open = null;
            for (ClientSettingsC2S.Setting setting : mod.settings()) {
                if (!KEY.matcher(setting.key()).matches()) continue;
                if (setting.kind().equals("section") || setting.kind().equals("note")) {
                    if (++marks > MOST_MARKS_PER_MOD) continue;
                    boolean section = setting.kind().equals("section");
                    String id = mod.id() + ":" + setting.key();
                    var known = marked.get(id);
                    if (known == null && registered.incrementAndGet() > MOST_REGISTERED) {
                        registered.decrementAndGet();
                    } else if (known == null) {
                        SettingsRegistry.GroupImpl group = placed(registry, mod, open);
                        if (section) {
                            group.section(setting.label(), blank(setting.description()),
                                Boolean.parseBoolean(setting.attr("collapsed", "false")));
                        } else {
                            group.note(setting.label());
                        }
                        known = java.util.Optional.ofNullable(section ? group.openSection() : null);
                        marked.put(id, known);
                    }
                    if (section) open = known == null ? null : known.orElse(null);
                    continue;
                }
                if (++settings > MOST_SETTINGS_PER_MOD) break;
                Boolean was = enabledByPlayer.computeIfAbsent(player.getUUID(), id -> new ConcurrentHashMap<>())
                    .put(mod.id() + ":" + setting.key(), Boolean.parseBoolean(setting.attr("enabled", "true")));
                if (was != null && was != Boolean.parseBoolean(setting.attr("enabled", "true"))) enablingMoved = true;
                mine.put(mod.id() + ":" + setting.key(), setting.value());
                if (registry.find(mod.id(), setting.key()) == null) {
                    if (registered.incrementAndGet() > MOST_REGISTERED) {
                        registered.decrementAndGet();
                        continue;
                    }
                    register(placed(registry, mod, open), mod, setting);
                }
            }
        }
        if (enablingMoved) enablingMoved(player);
    }

    /** A setting that became changeable, or stopped being, is drawn so on a page already open. */
    private static void enablingMoved(ServerPlayer player) {
        PandoricalApi.settingsImpl().refreshIfOpen(player);
    }

    /** A client mod's check turned down a value the screen sent: say why on the page, and show what the client kept. */
    public static void refused(ServerPlayer player, justfatlard.pandorical.protocol.ClientSettingRefusedC2S payload) {
        if (!MOD_ID.matcher(payload.modId()).matches() || !KEY.matcher(payload.key()).matches()) return;
        String id = payload.modId() + ":" + payload.key();
        Map<String, String> mine = values.get(player.getUUID());
        if (mine == null || !mine.containsKey(id)) return;
        mine.put(id, payload.value());
        String reason = payload.reason().length() > 200 ? payload.reason().substring(0, 200) : payload.reason();
        PandoricalApi.settingsImpl().clientRefused(player, id, reason);
    }

    public static void forget(ServerPlayer player) {
        enabledByPlayer.remove(player.getUUID());
        byPlayer.remove(player.getUUID());
        values.remove(player.getUUID());
        filesByPlayer.remove(player.getUUID());
        aboutByPlayer.remove(player.getUUID());
        configurableByPlayer.remove(player.getUUID());
        previews.remove(player.getUUID());
        ModIcons.forget(player);
    }

    /**
     * A picture per option, for settings whose choices are shapes; keyed "mod:key:value".
     *
     * <p>Kept for the server rather than per player, because a setting is registered once for
     * everybody and its layout has to be decided then. Two players on different builds of the
     * same mod would share whichever arrived last, which costs a wrong picture beside a right
     * name; threading a player through the registration to avoid that buys very little.
     */
    private static final Map<String, String> previews = new ConcurrentHashMap<>();

    public static void declarePreviews(ServerPlayer player,
            justfatlard.pandorical.protocol.SettingPreviewsC2S payload) {
        for (var entry : payload.entries()) {
            if (!MOD_ID.matcher(entry.modId()).matches() || !KEY.matcher(entry.key()).matches()) continue;
            previews.put(entry.modId() + ":" + entry.key() + ":" + entry.value(), entry.texture());
        }
    }

    /** The picture for one option, or null where no client has sent one. */
    private static String previewOf(String modId, String key, String value) {
        return value == null ? null : previews.get(modId + ":" + key + ":" + value);
    }

    /** Whether this setting has pictures at all, which decides whether it is given room for one. */
    private static boolean hasPreviews(String modId, String key) {
        String start = modId + ":" + key + ":";
        for (String each : previews.keySet()) {
            if (each.startsWith(start)) return true;
        }
        return false;
    }

    public static List<ModCatalog.ModInfo> of(ServerPlayer player) {
        List<ModCatalog.ModInfo> out = new ArrayList<>();
        for (ClientSettingsC2S.Mod mod : byPlayer.getOrDefault(player.getUUID(), List.of())) {
            out.add(new ModCatalog.ModInfo(mod.id(), mod.name(), mod.version() + "  (this client)",
                mod.authors(), mod.description(), mod.readme()));
        }
        return out;
    }

    /**
     * The mod's client group, declaring under {@code section}, or above its first heading with none.
     * Fetching a group closes whatever section it had open, so without this every client setting
     * stood above every heading on the server's page, whatever the client's page put it under.
     */
    private static SettingsRegistry.GroupImpl placed(SettingsRegistry registry, ClientSettingsC2S.Mod mod,
            SettingsRegistry.SectionMark section) {
        SettingsRegistry.GroupImpl group = (SettingsRegistry.GroupImpl) registry.clientGroup(mod.id(), mod.name());
        if (section != null) group.resume(section);
        return group;
    }

    /** Once per key, from the first client that declares it: the schema is the mod's, not the player's. */
    private static void register(SettingsApi.Group group, ClientSettingsC2S.Mod mod, ClientSettingsC2S.Setting setting) {
        String id = mod.id() + ":" + setting.key();
        SettingsApi.Setting<?> made = switch (setting.kind()) {
            case "decimal" -> {
                double min = decimal(setting.attr("min", "0"), 0);
                double max = decimal(setting.attr("max", "1"), 1);
                double step = decimal(setting.attr("step", "0.1"), 0.1);
                double fallback = decimal(setting.attr("default", setting.value()), min);
                yield group.decimal(setting.key(), setting.label(), min, max, step, fallback)
                    .backedBy(p -> decimal(stored(p, id, setting.value()), fallback),
                        (p, v) -> push(p, mod.id(), setting.key(), id, String.valueOf(v)));
            }
            case "text" -> {
                int maxLength = parse(setting.attr("maxLength", "256"), 256);
                yield group.text(setting.key(), setting.label(), maxLength, setting.attr("default", setting.value()))
                    .backedBy(p -> stored(p, id, setting.value()),
                        (p, v) -> push(p, mod.id(), setting.key(), id, v));
            }
            case "color" -> {
                boolean alpha = Boolean.parseBoolean(setting.attr("alpha", "false"));
                Integer parsed = Colors.parse(setting.attr("default", setting.value()), alpha);
                int fallback = parsed == null ? 0xFFFFFFFF : parsed;
                yield group.color(setting.key(), setting.label(), alpha, fallback)
                    .backedBy(p -> {
                            Integer v = Colors.parse(stored(p, id, setting.value()), alpha);
                            return v == null ? fallback : v;
                        },
                        (p, v) -> push(p, mod.id(), setting.key(), id, Colors.format(v, true)));
            }
            case "strings" -> {
                int maxLength = parse(setting.attr("maxLength", "256"), 256);
                yield group.strings(setting.key(), setting.label(), maxLength, jsonList(setting.attr("default", setting.value())))
                    .backedBy(p -> jsonList(stored(p, id, setting.value())),
                        (p, v) -> push(p, mod.id(), setting.key(), id, GSON.toJson(v)));
            }
            default -> null;
        };
        if (made != null) {
            made.describe(blank(setting.description()));
            finish(made, setting, id);
            return;
        }
        switch (setting.kind()) {
            case "toggle" -> finish(group.toggle(setting.key(), setting.label(), Boolean.parseBoolean(setting.attr("default", setting.value())))
                .describe(blank(setting.description()))
                .backedBy(p -> Boolean.parseBoolean(stored(p, id, setting.value())),
                    (p, v) -> push(p, mod.id(), setting.key(), id, String.valueOf(v))), setting, id);
            case "number" -> finish(group.number(setting.key(), setting.label(), setting.min(), setting.max(), setting.step(),
                    parse(setting.attr("default", setting.value()), setting.min()))
                .describe(blank(setting.description()))
                .backedBy(p -> parse(stored(p, id, setting.value()), setting.min()),
                    (p, v) -> push(p, mod.id(), setting.key(), id, String.valueOf(v))), setting, id);
            default -> finish(group.choice(setting.key(), setting.label(), setting.options(), setting.attr("default", setting.value()),
                    hasPreviews(mod.id(), setting.key())
                        ? value -> previewOf(mod.id(), setting.key(), value) : null)
                .describe(blank(setting.description()))
                .backedBy(p -> stored(p, id, setting.value()),
                    (p, v) -> push(p, mod.id(), setting.key(), id, v)), setting, id);
        }
    }

    private static final com.google.gson.Gson GSON = new com.google.gson.Gson();

    /**
     * What every client setting shares, from its attributes: a restart, whether it can be changed
     * now, and whether it has a default to reset to. One a client gave no default has none: the
     * value it happened to have when first declared is not a default.
     */
    private static <T> SettingsApi.Setting<T> finish(SettingsApi.Setting<T> made, ClientSettingsC2S.Setting setting, String id) {
        if (Boolean.parseBoolean(setting.attr("restart", "false"))) made.requiresRestart();
        made.enabledWhen(p -> enabledByPlayer.getOrDefault(p.getUUID(), Map.of()).getOrDefault(id, true));
        if (!setting.attrs().containsKey("default") && made instanceof SettingsRegistry.SettingImpl<T> impl) impl.withoutDefault();
        return made;
    }

    private static double decimal(String value, double fallback) {
        try { return Double.parseDouble(value); } catch (NumberFormatException e) { return fallback; }
    }

    private static List<String> jsonList(String json) {
        try {
            String[] read = GSON.fromJson(json, String[].class);
            return read == null ? List.of() : java.util.Arrays.stream(read).filter(java.util.Objects::nonNull).toList();
        } catch (RuntimeException e) {
            return List.of();
        }
    }

    private static String blank(String description) {
        return description == null || description.isEmpty() ? null : description;
    }

    private static int parse(String value, int fallback) {
        try { return Integer.parseInt(value); } catch (NumberFormatException e) { return fallback; }
    }

    private static String stored(ServerPlayer player, String id, String fallback) {
        Map<String, String> mine = values.get(player.getUUID());
        return mine == null ? fallback : mine.getOrDefault(id, fallback);
    }

    private static void push(ServerPlayer player, String modId, String key, String id, String value) {
        values.computeIfAbsent(player.getUUID(), u -> new ConcurrentHashMap<>()).put(id, value);
        if (ServerPlayNetworking.canSend(player, ClientSettingS2C.TYPE)) {
            ServerPlayNetworking.send(player, new ClientSettingS2C(modId, key, value));
        }
    }
}
