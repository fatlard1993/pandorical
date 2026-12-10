package justfatlard.pandorical.api;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.Identifier;

/**
 * One of the richer ambience's shared moods, from {@code data/<namespace>/ambience_mood/<name>.json}:
 * its label for a screen, how much nature hushes (0 to 1), and the strand ids it plays and mutes.
 * See {@link PandoricalApi#setMood}.
 */
public record AmbienceMood(Identifier id, String label, float hush, List<String> play, List<String> mute) {
    /** The server values it asks for, each named under this source: {@code source|hush} and the rest. */
    public Map<String, Float> values(String source) {
        Map<String, Float> values = new LinkedHashMap<>();
        if (hush > 0.0F) values.put(source + "|hush", hush);
        for (String strand : play) values.put(source + "|play:" + strand, 1.0F);
        for (String strand : mute) values.put(source + "|mute:" + strand, 1.0F);
        return values;
    }
}
