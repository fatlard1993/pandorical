package justfatlard.pandorical.client.ambience;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.io.Reader;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import justfatlard.pandorical.Pandorical;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;

/** Every strand the loaded resource packs have, read again on each resource reload (F3+T included). */
public final class Strands implements SimpleSynchronousResourceReloadListener {
    private static final String DIRECTORY = "ambience";
    private static final String SUFFIX = ".json";
    private static final Gson GSON = new Gson();

    private static volatile List<Strand> all = List.of();
    /**
     * What an item sounds like in its wearer's steps when that is not its equip sound, by item id
     * or {@code #tag}: from {@code assets/<namespace>/ambience_worn/*.json}, each an object of
     * those to sound ids.
     */
    private static volatile Map<String, Identifier> worn = Map.of();
    private static final String WORN_DIRECTORY = "ambience_worn";

    /** The sound this item makes in its wearer's steps in place of its equip sound, if one is given. */
    public static @org.jspecify.annotations.Nullable Identifier wornSound(net.minecraft.world.item.ItemStack stack) {
        Map<String, Identifier> now = worn;
        if (now.isEmpty() || stack.isEmpty()) return null;
        Identifier byId = now.get(stack.typeHolder().unwrapKey().map(key -> key.identifier().toString()).orElse(""));
        if (byId != null) return byId;
        for (var entry : now.entrySet()) {
            if (entry.getKey().startsWith("#") && stack.is(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM,
                Identifier.parse(entry.getKey().substring(1))))) return entry.getValue();
        }
        return null;
    }

    /**
     * Sounds made from the game's own by shaping and layering, from
     * {@code assets/<namespace>/composed/*.json}: each is played wherever anything asks the game
     * for a sound of its id, as a mod's server does with any sound. Written as a strand is, its
     * sound, pitch, shaping, layers and pattern; no kind or amount, as it plays when asked.
     */
    private static final String COMPOSED_DIRECTORY = "composed";
    private static volatile Map<Identifier, Strand> composed = Map.of();

    public static @org.jspecify.annotations.Nullable Strand composed(Identifier id) {
        return composed.get(id);
    }

    public static java.util.Collection<Strand> allComposed() {
        return composed.values();
    }

    public static List<Strand> all() {
        return all;
    }

    /**
     * The game lists a folder by the start of each path, so {@code ambience} alone would take in
     * {@code ambience_worn}'s files as strands too.
     */
    static ResourceManager.Selector in(String directory) {
        return id -> id.getPath().startsWith(directory + "/") && id.getPath().endsWith(SUFFIX);
    }

    @Override
    public Identifier getFabricId() {
        return Identifier.fromNamespaceAndPath("pandorical", DIRECTORY);
    }

    @Override
    public void onResourceManagerReload(ResourceManager manager) {
        List<Strand> loaded = new ArrayList<>();
        for (var entry : manager.listResources(DIRECTORY, in(DIRECTORY)).entrySet()) {
            Identifier file = entry.getKey();
            String path = file.getPath();
            Identifier id = Identifier.fromNamespaceAndPath(file.getNamespace(),
                path.substring(DIRECTORY.length() + 1, path.length() - SUFFIX.length()));
            try (Reader reader = entry.getValue().openAsReader()) {
                loaded.add(Strand.parse(id, GSON.fromJson(reader, JsonObject.class)));
            } catch (Exception e) {
                Pandorical.LOGGER.warn("[pandorical] ambience strand {} left out: {}", id, e.getMessage());
            }
        }
        Map<String, Identifier> wornLoaded = new java.util.HashMap<>();
        for (var entry : manager.listResources(WORN_DIRECTORY, in(WORN_DIRECTORY)).entrySet()) {
            try (Reader reader = entry.getValue().openAsReader()) {
                for (var pair : GSON.fromJson(reader, JsonObject.class).entrySet()) {
                    wornLoaded.put(pair.getKey(), Identifier.parse(pair.getValue().getAsString()));
                }
            } catch (Exception e) {
                Pandorical.LOGGER.warn("[pandorical] worn sounds {} left out: {}", entry.getKey(), e.getMessage());
            }
        }
        worn = Map.copyOf(wornLoaded);
        Map<Identifier, Strand> composedLoaded = new java.util.HashMap<>();
        for (var entry : manager.listResources(COMPOSED_DIRECTORY, in(COMPOSED_DIRECTORY)).entrySet()) {
            Identifier file = entry.getKey();
            String path = file.getPath();
            Identifier id = Identifier.fromNamespaceAndPath(file.getNamespace(),
                path.substring(COMPOSED_DIRECTORY.length() + 1, path.length() - SUFFIX.length()));
            try (Reader reader = entry.getValue().openAsReader()) {
                JsonObject json = GSON.fromJson(reader, JsonObject.class);
                json.addProperty("kind", "call");
                json.addProperty("amount", "0");
                composedLoaded.put(id, Strand.parse(id, json));
            } catch (Exception e) {
                Pandorical.LOGGER.warn("[pandorical] composed sound {} left out: {}", id, e.getMessage());
            }
        }
        composed = Map.copyOf(composedLoaded);
        loaded.sort(Comparator.comparing(strand -> strand.id().toString()));
        all = List.copyOf(loaded);
        Pandorical.LOGGER.info("[pandorical] {} ambience strands, {} composed sounds", all.size(), composed.size());
    }
}
