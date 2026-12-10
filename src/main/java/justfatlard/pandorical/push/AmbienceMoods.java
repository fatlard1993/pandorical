package justfatlard.pandorical.push;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.Reader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import justfatlard.pandorical.Pandorical;
import justfatlard.pandorical.api.AmbienceMood;
import justfatlard.pandorical.api.PandoricalApi;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;
import org.jspecify.annotations.Nullable;

/**
 * Moods for the richer ambience, shared by every mod: a name for a set of server rules, how much
 * nature hushes and which strands play and which are muted. Data, in
 * {@code data/<namespace>/ambience_mood/<name>.json}; Pandorical ships calm, tense, stormy and
 * silent. Put on a player with {@link PandoricalApi#setMood}, which sends the rules under the
 * caller's source name; the client never needs to know moods exist.
 */
public final class AmbienceMoods implements SimpleSynchronousResourceReloadListener {
    private static final String DIRECTORY = "ambience_mood";
    private static final String SUFFIX = ".json";
    private static final Gson GSON = new Gson();

    private static volatile Map<Identifier, AmbienceMood> moods = Map.of();
    /** What each player was last sent for each source's mood. */
    private static final Map<UUID, Map<String, Map<String, Float>>> told = new HashMap<>();

    public static void register() {
        ResourceManagerHelper.get(PackType.SERVER_DATA).registerReloadListener(new AmbienceMoods());
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> told.remove(handler.getPlayer().getUUID()));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> told.clear());
    }

    public static Map<Identifier, AmbienceMood> all() {
        return moods;
    }

    /** A mood by id; a bare name is Pandorical's, and {@code minecraft:tense} as a command reads it falls back to it too. */
    public static @Nullable AmbienceMood find(@Nullable String name) {
        if (name == null || name.isBlank()) return null;
        Identifier id = Identifier.tryParse(name.contains(":") ? name : "pandorical:" + name);
        if (id == null) return null;
        AmbienceMood mood = moods.get(id);
        if (mood == null && id.getNamespace().equals("minecraft")) mood = moods.get(Identifier.fromNamespaceAndPath("pandorical", id.getPath()));
        return mood;
    }

    /**
     * Puts this mood on the player under the source's name, taking back whatever mood the same
     * source had set before; {@code null} (or an unknown mood) takes it away.
     */
    public static boolean set(ServerPlayer player, String source, @Nullable String name) {
        AmbienceMood mood = find(name);
        Map<String, Float> now = mood == null ? Map.of() : mood.values(source);
        Map<String, Map<String, Float>> bySource = told.computeIfAbsent(player.getUUID(), id -> new HashMap<>());
        Map<String, Float> was = bySource.getOrDefault(source, Map.of());
        for (String key : was.keySet()) if (!now.containsKey(key)) PandoricalApi.setAmbience(player, key, 0.0F);
        now.forEach((key, value) -> {
            if (!value.equals(was.get(key))) PandoricalApi.setAmbience(player, key, value);
        });
        if (now.isEmpty()) bySource.remove(source);
        else bySource.put(source, Map.copyOf(now));
        if (bySource.isEmpty()) told.remove(player.getUUID());
        if (mood == null && name != null && !name.isBlank()) Pandorical.LOGGER.warn("[pandorical] no ambience mood {}; there are {}", name, moods.keySet());
        return mood != null || name == null || name.isBlank();
    }

    @Override
    public Identifier getFabricId() {
        return Identifier.fromNamespaceAndPath("pandorical", DIRECTORY);
    }

    @Override
    public void onResourceManagerReload(ResourceManager manager) {
        Map<Identifier, AmbienceMood> loaded = new HashMap<>();
        for (var entry : manager.listResources(DIRECTORY, id -> id.getPath().endsWith(SUFFIX)).entrySet()) {
            Identifier file = entry.getKey();
            String path = file.getPath();
            Identifier id = Identifier.fromNamespaceAndPath(file.getNamespace(), path.substring(DIRECTORY.length() + 1, path.length() - SUFFIX.length()));
            try (Reader reader = entry.getValue().openAsReader()) {
                JsonObject json = GSON.fromJson(reader, JsonObject.class);
                float hush = json.has("hush") ? Math.clamp(json.get("hush").getAsFloat(), 0.0F, 1.0F) : 0.0F;
                String label = json.has("label") ? json.get("label").getAsString() : id.getPath();
                loaded.put(id, new AmbienceMood(id, label, hush, strands(json, "play"), strands(json, "mute")));
            } catch (Exception e) {
                Pandorical.LOGGER.warn("[pandorical] ambience mood {} left out: {}", id, e.getMessage());
            }
        }
        moods = Map.copyOf(loaded);
    }

    private static List<String> strands(JsonObject json, String key) {
        List<String> strands = new ArrayList<>();
        if (!json.has(key)) return strands;
        for (JsonElement each : json.getAsJsonArray(key)) {
            Identifier id = Identifier.parse(each.getAsString().contains(":") ? each.getAsString() : "pandorical:" + each.getAsString());
            strands.add(id.toString());
        }
        return List.copyOf(strands);
    }
}
