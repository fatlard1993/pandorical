package justfatlard.pandorical.client.ambience;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.Locale;
import net.minecraft.resources.Identifier;

/**
 * One strand of the ambience, read from {@code assets/<namespace>/ambience/<name>.json}: a sound
 * any resource pack has, and how much of it the surroundings call for.
 *
 * <pre>{@code
 * {
 *   "family": "day",                       // wind, water, day, night, underground, strange; anything else is "added"
 *   "kind": "call",                        // "bed" loops beneath everything; "call" plays now and then
 *   "sound": "minecraft:entity.parrot.ambient",
 *   "volume": 0.18,
 *   "pitch": [1.4, 1.9],                   // one number, or a range picked from each time
 *   "amount": "outdoors * daylight * forest * (dawn ? 14 : 5)",
 *   "from": "bell",                        // optional: a call rings from the nearest bell instead of anywhere
 *   "muffled": true                        // optional: a call heard from indoors comes in quieter
 * }
 * }</pre>
 *
 * <p>For a bed, {@code amount} is its share of {@code volume}, faded toward; for a call, how many
 * times a minute. A pack replaces a strand by the same path, and silences one with {@code "amount": "0"}.
 */
public record Strand(Identifier id, Family family, Kind kind, Identifier sound,
        float volume, float lowPitch, float highPitch, Expression amount, From from, boolean muffled) {

    public enum Kind { BED, CALL }

    /** Where a call sounds from: anywhere around the player, or the nearest bell. */
    public enum From { AROUND, BELL }

    /** What the player can turn off on its own, each a setting. */
    public enum Family {
        WIND("wind", "Wind and leaves", "Wind in the open and up high, gusts, leaves rustling, grass in the breeze"),
        WATER("water", "Water and lava", "Rivers and shores, rain on the roof, lava lakes rumbling below"),
        DAY("day", "Wildlife by day", "Birds in woods and jungles, a dawn chorus, birdsong after rain, more where flowers grow"),
        NIGHT("night", "Wildlife by night", "Insects where fireflies sing and crops grow, foxes, wolves under a full moon, frogs"),
        UNDERGROUND("underground", "Underground", "Drips, a low rumble in the deep, bats, the deep dark, echoes in big caves"),
        STRANGE("strange", "Strange places", "The pale garden, frozen lands, the end"),
        VILLAGE("village", "Villages", "A bell at daybreak, when one is within earshot"),
        ADDED("added", "Added by mods and packs", "Strands other mods and resource packs bring");

        public final String key, label, description;

        Family(String key, String label, String description) {
            this.key = key;
            this.label = label;
            this.description = description;
        }

        static Family named(String key) {
            for (Family family : values()) if (family.key.equals(key)) return family;
            return ADDED;
        }
    }

    static Strand parse(Identifier id, JsonObject json) {
        Kind kind = Kind.valueOf(json.get("kind").getAsString().toUpperCase(Locale.ROOT));
        Family family = json.has("family") ? Family.named(json.get("family").getAsString()) : Family.ADDED;
        Identifier sound = Identifier.parse(json.get("sound").getAsString());
        float volume = json.has("volume") ? json.get("volume").getAsFloat() : 1.0F;
        float low = 1.0F, high = 1.0F;
        JsonElement pitch = json.get("pitch");
        if (pitch instanceof JsonArray range) {
            low = range.get(0).getAsFloat();
            high = range.get(1).getAsFloat();
        } else if (pitch != null) {
            low = high = pitch.getAsFloat();
        }
        From from = json.has("from") ? From.valueOf(json.get("from").getAsString().toUpperCase(Locale.ROOT)) : From.AROUND;
        boolean muffled = json.has("muffled") && json.get("muffled").getAsBoolean();
        return new Strand(id, family, kind, sound, volume, low, high, Expression.parse(json.get("amount").getAsString()), from, muffled);
    }
}
