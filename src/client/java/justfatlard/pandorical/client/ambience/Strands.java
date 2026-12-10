package justfatlard.pandorical.client.ambience;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.io.Reader;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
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

    public static List<Strand> all() {
        return all;
    }

    @Override
    public Identifier getFabricId() {
        return Identifier.fromNamespaceAndPath("pandorical", DIRECTORY);
    }

    @Override
    public void onResourceManagerReload(ResourceManager manager) {
        List<Strand> loaded = new ArrayList<>();
        for (var entry : manager.listResources(DIRECTORY, id -> id.getPath().endsWith(SUFFIX)).entrySet()) {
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
        loaded.sort(Comparator.comparing(strand -> strand.id().toString()));
        all = List.copyOf(loaded);
        Pandorical.LOGGER.info("[pandorical] {} ambience strands", all.size());
    }
}
