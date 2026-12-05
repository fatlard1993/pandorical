package justfatlard.pandorical.client.settings;

import justfatlard.pandorical.Pandorical;
import justfatlard.pandorical.client.api.ClientSettingsApi;
import justfatlard.pandorical.protocol.ClientModAboutC2S;
import justfatlard.pandorical.protocol.ClientSettingS2C;
import justfatlard.pandorical.protocol.ClientSettingsC2S;
import justfatlard.pandorical.protocol.SettingPreviewsC2S;
import justfatlard.pandorical.settings.ModCatalog;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

import java.util.ArrayList;
import net.fabricmc.loader.api.metadata.Person;
import net.fabricmc.loader.api.metadata.ModMetadata;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.FabricLoader;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import com.google.gson.Gson;
import justfatlard.pandorical.protocol.ClientSettings2C2S;
import justfatlard.pandorical.protocol.ClientSettingRefusedC2S;
import justfatlard.pandorical.settings.Colors;
import org.jspecify.annotations.Nullable;

/** The client half: what client mods declared, sent to whichever server the player is on. */
public final class ClientSettings implements ClientSettingsApi {
    public static final ClientSettings INSTANCE = new ClientSettings();

    private final List<GroupImpl> groups = new ArrayList<>();

    private ClientSettings() {}

    @Override
    public Group group(String modId, String modName) {
        for (GroupImpl group : groups) {
            if (group.modId.equals(modId)) {
                // Each declaration starts outside any section: one part of a mod's heading is not
                // the next part's, as on the server.
                group.sectionOpen = false;
                return group;
            }
        }
        GroupImpl group = new GroupImpl(modId, modName);
        groups.add(group);
        return group;
    }

    @Override
    public void changed() {
        send();
    }

    /** Enough for a large pack, and a bound on what one client can make the server hold. */
    private static final int MOST_MODS = 256;
    /**
     * Characters of readme sent in all. A readme that would pass it is left out and its mod still
     * listed, so a big pack's report stays small enough to send.
     */
    private static final int MOST_README_CHARS = 250_000;

    /** Every declared preview, across every group; its own channel, so its own list. */
    private static final List<SettingPreviewsC2S.Entry> shapes = new ArrayList<>();

    /**
     * The pictures first, then the settings.
     *
     * <p>That order matters: the server decides when a setting is registered whether to leave
     * room for a picture beside it, and it can only know from what has already arrived.
     */
    public void sendShapes() {
        if (shapes.isEmpty() || !ClientPlayNetworking.canSend(SettingPreviewsC2S.TYPE)) return;
        ClientPlayNetworking.send(new SettingPreviewsC2S(List.copyOf(shapes)));
    }


    /**
     * Every mod on this client, with its settings where it has any.
     *
     * <p>It used to send only the mods that registered a setting, which meant the server's mod
     * screen listed a client mod if and only if it happened to be configurable - so Couch Controls
     * was there and Bundle Browser, which does just as much, was not. The screen is meant to be
     * everything the player is running.
     */
    public void send() {
        if (!ClientPlayNetworking.canSend(ClientSettingsC2S.TYPE)) return;

        boolean everything = ClientPlayNetworking.canSend(ClientSettings2C2S.TYPE);
        Map<String, GroupImpl> byMod = new LinkedHashMap<>();
        for (GroupImpl group : groups) byMod.put(group.modId, group);

        List<ClientSettingsC2S.Mod> mods = new ArrayList<>();
        List<ClientModAboutC2S.About> abouts = new ArrayList<>();
        int readmeChars = 0;
        for (ModContainer container : FabricLoader.getInstance().getAllMods()) {
            if (mods.size() >= MOST_MODS) break;
            ModMetadata meta = container.getMetadata();
            if (ModCatalog.isPlumbing(meta.getId())) continue;
            // A mod inside another is the other mod as far as anybody reading this is concerned.
            if (container.getContainingMod().isPresent()) continue;

            GroupImpl group = byMod.remove(meta.getId());
            List<ClientSettingsC2S.Setting> settings =
                group == null ? List.of() : group.describe(everything).settings();
            List<String> names = new ArrayList<>();
            for (Person person : meta.getAuthors()) names.add(person.getName());
            List<ModCatalog.Line> readme = ModCatalog.readmeOf(container);
            int chars = 0;
            for (ModCatalog.Line line : readme) chars += line.text().length();
            if (readmeChars + chars > MOST_README_CHARS) readme = List.of();
            else readmeChars += chars;
            mods.add(new ClientSettingsC2S.Mod(meta.getId(), meta.getName(),
                meta.getVersion().getFriendlyString(), String.join(", ", names),
                meta.getDescription(), readme, settings));
            abouts.add(justfatlard.pandorical.client.mods.ClientModIcons.aboutOf(container));
        }
        // A group whose mod the loader does not know about: keep it rather than lose its settings.
        for (GroupImpl group : byMod.values()) mods.add(group.describe(everything));

        if (everything) ClientPlayNetworking.send(new ClientSettings2C2S(mods));
        else ClientPlayNetworking.send(new ClientSettingsC2S(mods));
        if (ClientPlayNetworking.canSend(ClientModAboutC2S.TYPE)) ClientPlayNetworking.send(new ClientModAboutC2S(abouts));
        if (ClientPlayNetworking.canSend(justfatlard.pandorical.protocol.ClientConfigurableC2S.TYPE)) {
            List<String> configurable = new ArrayList<>(justfatlard.pandorical.client.mods.ModConfigScreens.configurable());
            if (configurable.size() > MOST_MODS) configurable = configurable.subList(0, MOST_MODS);
            ClientPlayNetworking.send(new justfatlard.pandorical.protocol.ClientConfigurableC2S(configurable));
        }
    }

    public void apply(ClientSettingS2C payload) {
        boolean dependent = false;
        for (GroupImpl group : groups) {
            if (!group.modId.equals(payload.modId())) continue;
            SettingImpl setting = group.settings.get(payload.key());
            if (setting == null) continue;
            String why = setting.offer(payload.value());
            if (why != null) {
                if (ClientPlayNetworking.canSend(ClientSettingRefusedC2S.TYPE)) {
                    ClientPlayNetworking.send(new ClientSettingRefusedC2S(group.modId, setting.key, why, setting.get.get()));
                }
                return;
            }
            dependent |= group.hasConditions();
        }
        // Another setting may have become changeable, or stopped being: the server is told.
        if (dependent) send();
    }

    /** A mod's group, for a screen drawn without a server; null where it declared no settings. */
    public @Nullable GroupImpl groupOf(String modId) {
        for (GroupImpl group : groups) {
            if (group.modId.equals(modId) && group.settings.values().stream().anyMatch(s -> !s.marker())) return group;
        }
        return null;
    }

    /** Every group declared on this client, for a screen drawn without a server. */
    public List<GroupImpl> groups() {
        return List.copyOf(groups);
    }

    private static final Gson GSON = new Gson();

    /**
     * One setting, or a section or note on the page, held as the strings the wire carries: the
     * same encoding the server stores and the client's own screen reads and writes.
     */
    public static final class SettingImpl {
        public final String key;
        public final String label;
        public final String description;
        public final String kind;
        public final Map<String, String> options;
        public final int min;
        public final int max;
        public final int step;
        public final Map<String, String> attrs = new LinkedHashMap<>();
        final Supplier<String> get;
        private final Consumer<String> apply;
        private final Function<String, Object> decode;
        private final Function<Object, String> encode;
        private final List<Function<Object, String>> checks = new ArrayList<>();
        @Nullable BooleanSupplier enabled;

        SettingImpl(String key, String label, String description, String kind, Map<String, String> options,
                int min, int max, int step, Supplier<String> get, Consumer<String> apply,
                Function<String, Object> decode, Function<Object, String> encode) {
            this.key = key;
            this.label = label;
            this.description = description == null ? "" : description;
            this.kind = kind;
            this.options = options;
            this.min = min;
            this.max = max;
            this.step = step;
            this.get = get;
            this.apply = apply;
            this.decode = decode;
            this.encode = encode;
        }

        public boolean marker() {
            return kind.equals("section") || kind.equals("note");
        }

        public String value() {
            return get.get();
        }

        public @Nullable String defaultValue() {
            return attrs.get("default");
        }

        public boolean enabled() {
            return enabled == null || enabled.getAsBoolean();
        }

        public boolean restart() {
            return Boolean.parseBoolean(attrs.getOrDefault("restart", "false"));
        }

        /** Why a player may not give this encoded value, or null when it will do. */
        public @Nullable String problem(String encoded) {
            Object value = decode.apply(encoded);
            if (value == null) return "That will not do";
            for (Function<Object, String> check : checks) {
                String why = check.apply(value);
                if (why != null && !why.isBlank()) return why;
            }
            return null;
        }

        /** Stored unless refused: why it was refused, or null. */
        public @Nullable String offer(String encoded) {
            String why = problem(encoded);
            if (why == null) apply.accept(encoded);
            return why;
        }

        ClientSettingsC2S.Setting shape(boolean withAttrs) {
            Map<String, String> sent = new LinkedHashMap<>(attrs);
            if (enabled != null) sent.put("enabled", String.valueOf(enabled()));
            return new ClientSettingsC2S.Setting(key, label, description, kind, options, min, max, step,
                marker() ? "" : get.get(), withAttrs ? sent : Map.of());
        }
    }

    public static final class GroupImpl implements Group {
        public final String modId;
        public final String modName;
        final Map<String, SettingImpl> settings = new LinkedHashMap<>();
        private @Nullable SettingImpl last;
        private boolean sectionOpen;
        private int markers;

        GroupImpl(String modId, String modName) {
            this.modId = modId;
            this.modName = modName;
        }

        /** In page order, sections and notes among them. */
        public List<SettingImpl> items() {
            return List.copyOf(settings.values());
        }

        boolean hasConditions() {
            for (SettingImpl setting : settings.values()) {
                if (setting.enabled != null) return true;
            }
            return false;
        }

        private Group add(SettingImpl setting) {
            boolean heading = setting.kind.equals("section");
            if (!heading && !sectionOpen && settings.values().stream().anyMatch(item -> item.kind.equals("section"))) {
                // Outside any section: above the page's first heading.
                List<SettingImpl> order = new ArrayList<>(settings.values());
                int first = 0;
                while (!order.get(first).kind.equals("section")) first++;
                order.add(first, setting);
                settings.clear();
                for (SettingImpl item : order) settings.put(item.key, item);
            } else {
                settings.put(setting.key, setting);
            }
            if (heading) sectionOpen = true;
            last = setting.marker() ? null : setting;
            return this;
        }

        @Override
        public Group toggle(String key, String label, String description, Supplier<Boolean> get, Consumer<Boolean> set) {
            return add(new SettingImpl(key, label, description, "toggle", Map.of(), 0, 0, 0,
                () -> String.valueOf(get.get()), v -> set.accept(Boolean.parseBoolean(v)),
                v -> v.equals("true") || v.equals("false") ? Boolean.parseBoolean(v) : null, String::valueOf));
        }

        @Override
        public Group choice(String key, String label, String description, Map<String, String> options,
                Supplier<String> get, Consumer<String> set) {
            return choice(key, label, description, options, Map.of(), get, set);
        }

        @Override
        public Group choice(String key, String label, String description, Map<String, String> options,
                Map<String, String> previews, Supplier<String> get, Consumer<String> set) {
            for (var shape : previews.entrySet()) {
                if (options.containsKey(shape.getKey())) {
                    shapes.add(new SettingPreviewsC2S.Entry(modId, key, shape.getKey(), shape.getValue()));
                }
            }
            return add(new SettingImpl(key, label, description, "choice", new LinkedHashMap<>(options), 0, 0, 0,
                get, set, v -> options.containsKey(v) ? v : null, String::valueOf));
        }

        @Override
        public Group number(String key, String label, String description, int min, int max, int step,
                Supplier<Integer> get, Consumer<Integer> set) {
            return add(new SettingImpl(key, label, description, "number", Map.of(), min, max, step,
                () -> String.valueOf(get.get()), v -> set.accept(Math.clamp(Integer.parseInt(v.strip()), min, max)),
                v -> {
                    try { return Math.clamp(Integer.parseInt(v.strip()), min, max); } catch (NumberFormatException e) { return null; }
                }, String::valueOf));
        }

        @Override
        public Group decimal(String key, String label, String description, double min, double max, double step,
                Supplier<Double> get, Consumer<Double> set) {
            Function<String, Object> decode = v -> {
                try {
                    double read = Double.parseDouble(v.strip());
                    if (!Double.isFinite(read)) return null;
                    return Math.clamp(min + Math.round((read - min) / step) * step, min, max);
                } catch (NumberFormatException e) {
                    return null;
                }
            };
            SettingImpl setting = new SettingImpl(key, label, description, "decimal", Map.of(), 0, 0, 0,
                () -> String.valueOf(get.get()), v -> set.accept((Double) decode.apply(v)), decode, String::valueOf);
            setting.attrs.put("min", String.valueOf(min));
            setting.attrs.put("max", String.valueOf(max));
            setting.attrs.put("step", String.valueOf(step));
            return add(setting);
        }

        @Override
        public Group text(String key, String label, String description, int maxLength,
                Supplier<String> get, Consumer<String> set) {
            SettingImpl setting = new SettingImpl(key, label, description, "text", Map.of(), 0, 0, 0,
                get, set, v -> v.length() <= maxLength ? v : null, String::valueOf);
            setting.attrs.put("maxLength", String.valueOf(maxLength));
            return add(setting);
        }

        @Override
        public Group color(String key, String label, String description, boolean alpha,
                Supplier<Integer> get, Consumer<Integer> set) {
            SettingImpl setting = new SettingImpl(key, label, description, "color", Map.of(), 0, 0, 0,
                () -> Colors.format(get.get(), true), v -> set.accept(Colors.parse(v, alpha)),
                v -> Colors.parse(v, alpha), v -> Colors.format((Integer) v, true));
            setting.attrs.put("alpha", String.valueOf(alpha));
            return add(setting);
        }

        @Override
        public Group strings(String key, String label, String description, int maxLength,
                Supplier<List<String>> get, Consumer<List<String>> set) {
            Function<String, Object> decode = v -> {
                try {
                    String[] read = GSON.fromJson(v, String[].class);
                    if (read == null) return null;
                    for (String entry : read) {
                        if (entry == null || entry.length() > maxLength) return null;
                    }
                    return List.of(read);
                } catch (RuntimeException e) {
                    return null;
                }
            };
            @SuppressWarnings("unchecked")
            SettingImpl setting = new SettingImpl(key, label, description, "strings", Map.of(), 0, 0, 0,
                () -> GSON.toJson(get.get()), v -> set.accept((List<String>) decode.apply(v)), decode, GSON::toJson);
            setting.attrs.put("maxLength", String.valueOf(maxLength));
            return add(setting);
        }

        @Override
        public Group section(String title, String description, boolean collapsed) {
            SettingImpl mark = new SettingImpl("section." + markers++, title, description, "section", Map.of(), 0, 0, 0,
                () -> "", v -> {}, v -> null, String::valueOf);
            mark.attrs.put("collapsed", String.valueOf(collapsed));
            return add(mark);
        }

        @Override
        public Group note(String text) {
            return add(new SettingImpl("note." + markers++, text, "", "note", Map.of(), 0, 0, 0,
                () -> "", v -> {}, v -> null, String::valueOf));
        }

        private SettingImpl last(String what) {
            if (last == null) throw new IllegalStateException(what + " needs a setting declared before it");
            return last;
        }

        @Override
        public <T> Group defaultsTo(T value) {
            SettingImpl setting = last("defaultsTo");
            setting.attrs.put("default", setting.encode.apply(value));
            return this;
        }

        @Override
        @SuppressWarnings("unchecked")
        public <T> Group check(Function<T, String> problem) {
            last("check").checks.add(value -> problem.apply((T) value));
            return this;
        }

        @Override
        public Group restart() {
            last("restart").attrs.put("restart", "true");
            return this;
        }

        @Override
        public Group enabledWhen(BooleanSupplier condition) {
            last("enabledWhen").enabled = condition;
            return this;
        }

        /** The kinds the first packet knew; a server that only reads it gets these and nothing else. */
        private static final java.util.Set<String> FIRST_KINDS = java.util.Set.of("toggle", "choice", "number");

        ClientSettingsC2S.Mod describe(boolean everything) {
            ModCatalog.ModInfo info = ModCatalog.find(modId);
            List<ModCatalog.Line> readme = info != null ? info.readme() : List.of();
            List<ClientSettingsC2S.Setting> shaped = new ArrayList<>();
            for (SettingImpl setting : settings.values()) {
                if (!everything && !FIRST_KINDS.contains(setting.kind)) continue;
                shaped.add(setting.shape(everything));
            }
            return new ClientSettingsC2S.Mod(modId, info != null ? info.name() : modName,
                info != null ? info.version() : "", info != null ? info.authors() : "",
                info != null ? info.description() : "", readme, shaped);
        }
    }

    static {
        Pandorical.LOGGER.debug("Client settings registry ready");
    }
}
