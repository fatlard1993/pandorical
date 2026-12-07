package justfatlard.pandorical.screenfile;

import java.io.Reader;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import justfatlard.pandorical.Pandorical;
import justfatlard.pandorical.api.ComponentType;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.ScreenBuilder;
import justfatlard.pandorical.api.ScreenFileApi;
import justfatlard.pandorical.protocol.ComponentDef;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.resources.ResourceManager;
import org.jspecify.annotations.Nullable;

/** Screens read from datapacks, and the one each player has open. */
public final class ScreenFiles implements ScreenFileApi {
    public static final ScreenFiles INSTANCE = new ScreenFiles();
    public static final String SCREEN_TYPE = "pandorical_shown";
    private static final String FOLDER = "pandorical/screens";
    /** Kinds a data screen can hold: every one but those that need a container behind them. */
    private static final Set<String> TYPES = Set.of("panel", "scroll_panel", "text", "button", "text_input", "sprite",
        "item_icon", "map", "radar", "particle_burst", "dial", "pixel_canvas", "player_face", "keys");

    /** A screen as written: its size, its title, its components, and which of them are buttons. */
    public record Written(int width, int height, String title, List<ComponentDef> components, Set<String> buttons) {}

    private record Open(String screenId, Set<String> buttons, Pressed pressed) {}

    private volatile Map<Identifier, Written> screens = Map.of();
    private final Map<UUID, Open> open = new ConcurrentHashMap<>();
    private final AtomicBoolean registered = new AtomicBoolean();
    private long opened;

    private ScreenFiles() {}

    public static void register() {
        ServerLifecycleEvents.SERVER_STARTED.register(server -> INSTANCE.read(server.getResourceManager()));
        ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, manager, ok) -> {
            if (ok) INSTANCE.read(manager);
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            INSTANCE.screens = Map.of();
            INSTANCE.open.clear();
        });
    }

    private void read(ResourceManager manager) {
        Map<Identifier, Written> read = new LinkedHashMap<>();
        manager.listResources(FOLDER, file -> file.getPath().endsWith(".json")).forEach((file, resource) -> {
            String path = file.getPath();
            Identifier id = Identifier.fromNamespaceAndPath(file.getNamespace(), path.substring(FOLDER.length() + 1, path.length() - ".json".length()));
            try (Reader reader = resource.openAsReader()) {
                read.put(id, parse(JsonParser.parseReader(reader).getAsJsonObject()));
            } catch (Exception e) {
                Pandorical.LOGGER.warn("Screen {} could not be read: {}", id, e.getMessage());
            }
        });
        this.screens = Map.copyOf(read);
        if (!read.isEmpty()) Pandorical.LOGGER.info("Read {} data screens", read.size());
    }

    /** A screen file's contents, checked: a reason in the exception for anything wrong with it. */
    public static Written parse(JsonObject json) {
        int width = number(json, "width", 200, 16, 1000);
        int height = number(json, "height", 120, 16, 1000);
        String title = json.has("title") ? json.get("title").getAsString() : "";
        if (!json.has("components") || !json.get("components").isJsonArray()) throw new IllegalArgumentException("it has no components list");
        Set<String> ids = new HashSet<>();
        Set<String> buttons = new HashSet<>();
        List<ComponentDef> components = components(json.getAsJsonArray("components"), ids, buttons);
        return new Written(width, height, title, components, Set.copyOf(buttons));
    }

    private static List<ComponentDef> components(JsonArray array, Set<String> ids, Set<String> buttons) {
        List<ComponentDef> out = new ArrayList<>();
        for (JsonElement element : array) {
            if (!element.isJsonObject()) throw new IllegalArgumentException("a component is not an object");
            JsonObject c = element.getAsJsonObject();
            String id = c.has("id") ? c.get("id").getAsString() : "";
            if (id.isBlank()) throw new IllegalArgumentException("a component has no id");
            if (!ids.add(id)) throw new IllegalArgumentException("two components are called " + id);
            String type = c.has("type") ? c.get("type").getAsString() : "";
            if (!TYPES.contains(type)) throw new IllegalArgumentException(id + "'s type " + type + " is not one a data screen holds: " + String.join(", ", new java.util.TreeSet<>(TYPES)));
            if (type.equals(ComponentType.BUTTON)) buttons.add(id);
            Map<String, String> props = new LinkedHashMap<>();
            if (c.has("props")) {
                for (Map.Entry<String, JsonElement> prop : c.getAsJsonObject("props").entrySet()) {
                    props.put(prop.getKey(), prop.getValue().isJsonPrimitive() ? prop.getValue().getAsString() : prop.getValue().toString());
                }
            }
            List<ComponentDef> children = c.has("children") ? components(c.getAsJsonArray("children"), ids, buttons) : List.of();
            out.add(new ComponentDef(id, type, number(c, "x", 0, -1000, 1000), number(c, "y", 0, -1000, 1000),
                number(c, "w", 0, 0, 1000), number(c, "h", 0, 0, 1000), props, children));
        }
        return out;
    }

    private static int number(JsonObject json, String key, int otherwise, int least, int most) {
        if (!json.has(key)) return otherwise;
        int value = json.get(key).getAsInt();
        if (value < least || value > most) throw new IllegalArgumentException(key + " " + value + " is not between " + least + " and " + most);
        return value;
    }

    /** Every {word} in every prop and the title, filled in from the words given. */
    public static List<ComponentDef> fill(List<ComponentDef> components, Map<String, String> words) {
        List<ComponentDef> out = new ArrayList<>(components.size());
        for (ComponentDef c : components) {
            Map<String, String> props = new LinkedHashMap<>();
            c.props().forEach((key, value) -> props.put(key, fill(value, words)));
            out.add(new ComponentDef(c.id(), c.type(), c.x(), c.y(), c.width(), c.height(), props, fill(c.children(), words)));
        }
        return out;
    }

    public static String fill(String text, Map<String, String> words) {
        String out = text;
        for (Map.Entry<String, String> word : words.entrySet()) out = out.replace("{" + word.getKey() + "}", word.getValue());
        return out;
    }

    public @Nullable Written written(Identifier id) {
        return this.screens.get(id);
    }

    @Override
    public Set<Identifier> ids() {
        return this.screens.keySet();
    }

    @Override
    public boolean exists(Identifier id) {
        return this.screens.containsKey(id);
    }

    @Override
    public boolean show(ServerPlayer player, Identifier id, Map<String, String> words, Pressed pressed) {
        Written written = this.screens.get(id);
        if (written == null || !PandoricalApi.isAvailable(player)) return false;
        this.listen();
        Map<String, String> all = new LinkedHashMap<>(words);
        all.putIfAbsent("clicker", player.getName().getString());
        String screenId = SCREEN_TYPE + ":" + player.getUUID() + ":" + (++this.opened);
        ScreenBuilder builder = new ScreenBuilder(SCREEN_TYPE).id(screenId).size(written.width(), written.height()).title(fill(written.title(), all));
        for (ComponentDef component : fill(written.components(), all)) builder.component(component);
        Open before = this.open.put(player.getUUID(), new Open(screenId, written.buttons(), pressed));
        PandoricalApi.screens().open(player, builder.build());
        if (before != null) before.pressed().pressed(player, null);
        return true;
    }

    @Override
    public void close(ServerPlayer player) {
        Open was = this.open.remove(player.getUUID());
        if (was == null) return;
        PandoricalApi.screens().close(player, was.screenId());
        was.pressed().pressed(player, null);
    }

    /** As the dialog listens: a button its own, a close of its own screen, a player gone. */
    private void listen() {
        if (!this.registered.compareAndSet(false, true)) return;
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            Open was = this.open.remove(handler.getPlayer().getUUID());
            if (was != null) was.pressed().pressed(handler.getPlayer(), null);
        });
        PandoricalApi.screens().onClose(SCREEN_TYPE, player -> {
            Open was = this.open.get(player.getUUID());
            String showing = PandoricalApi.getOpenScreenId(player.getUUID());
            if (was == null || (showing != null && !showing.equals(was.screenId()))) return;
            this.open.remove(player.getUUID());
            was.pressed().pressed(player, null);
        });
        PandoricalApi.screens().onActionFallback(SCREEN_TYPE, (player, data) -> {
            String id = data.get("_componentId");
            if (id == null) return;
            MinecraftServer server = player.level().getServer();
            server.execute(() -> {
                Open was = this.open.get(player.getUUID());
                // Only a button the screen has: anything else a client sends leaves it open.
                if (was == null || !was.buttons().contains(id)) return;
                this.open.remove(player.getUUID());
                PandoricalApi.screens().close(player, was.screenId());
                was.pressed().pressed(player, id);
            });
        });
    }
}
