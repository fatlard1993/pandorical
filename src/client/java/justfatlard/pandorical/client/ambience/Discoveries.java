package justfatlard.pandorical.client.ambience;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import justfatlard.pandorical.client.settings.ClientPrefs;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundSource;

/**
 * The first time a player steps into a kind of structure in a world, a soft chime and its name
 * over the hotbar. Which structure they are in is the server's to say, so this only happens on a
 * server running Pandorical; what has been found is kept per world and server.
 */
final class Discoveries {
    private Discoveries() {}

    static final String KEY = "ambience_discoveries";
    private static final String FOUND = "ambience_found";

    private static Set<String> inside = Set.of();
    private static @org.jspecify.annotations.Nullable Set<String> found;
    private static @org.jspecify.annotations.Nullable Boolean on;

    static void notice(Minecraft client) {
        Set<String> now = new HashSet<>();
        for (String name : Ambience.sentNames()) {
            if (name.startsWith("structure:") && !name.startsWith("structure:#")) now.add(name.substring("structure:".length()));
        }
        if (now.equals(inside)) return;
        Set<String> arrived = new HashSet<>(now);
        arrived.removeAll(inside);
        inside = now;
        if (!on() || arrived.isEmpty()) return;
        String world = world(client);
        for (String structure : arrived) {
            if (!found().add(world + "|" + structure)) continue;
            ClientPrefs.set(FOUND, String.join(",", found()));
            Strand motif = motif(structure);
            if (motif != null) Ambience.playComposed(motif);
            else client.getSoundManager().play(AmbienceSound.Voice.plain(null, Identifier.withDefaultNamespace("block.amethyst_block.resonate"),
                SoundSource.AMBIENT, 0.5F, 0.8F, 0, SoundInstance.Attenuation.NONE, 0, 0, 0, true));
            client.gui.hud.setOverlayMessage(Component.literal(name(structure)), false);
            return;
        }
    }

    /**
     * The structure's own few notes, {@code composed/motif/<path>.json} in its namespace, or a
     * family's: {@code village_plains} has {@code motif/village}'s, {@code ocean_ruin_cold}
     * {@code motif/ocean_ruin}'s. Null for the plain chime.
     */
    private static @org.jspecify.annotations.Nullable Strand motif(String structure) {
        Identifier id = Identifier.tryParse(structure);
        if (id == null) return null;
        for (String path = id.getPath(); !path.isEmpty(); path = path.contains("_") ? path.substring(0, path.lastIndexOf('_')) : "") {
            Strand motif = Strands.composed(Identifier.fromNamespaceAndPath(id.getNamespace(), "motif/" + path));
            if (motif != null) return motif;
        }
        return null;
    }

    /** "minecraft:woodland_mansion" as "Woodland mansion"; a mod's lang file can name it with {@code structure.<namespace>.<path>}. */
    private static String name(String structure) {
        Identifier id = Identifier.tryParse(structure);
        if (id == null) return structure;
        String words = id.getPath().replace('/', ' ').replace('_', ' ');
        String plain = words.isEmpty() ? structure : words.substring(0, 1).toUpperCase(Locale.ROOT) + words.substring(1);
        return Component.translatableWithFallback("structure." + id.getNamespace() + "." + id.getPath().replace('/', '.'), plain).getString();
    }

    private static String world(Minecraft client) {
        if (client.getSingleplayerServer() != null) return "local:" + client.getSingleplayerServer().getWorldData().getLevelName();
        return client.getCurrentServer() != null ? client.getCurrentServer().ip : "?";
    }

    private static Set<String> found() {
        if (found == null) {
            found = new HashSet<>();
            for (String entry : ClientPrefs.get(FOUND, "").split(",")) if (!entry.isBlank()) found.add(entry);
        }
        return found;
    }

    static boolean on() {
        if (on == null) on = ClientPrefs.getBoolean(KEY, true);
        return on;
    }

    static void setOn(boolean value) {
        on = value;
        ClientPrefs.set(KEY, value);
    }
}
