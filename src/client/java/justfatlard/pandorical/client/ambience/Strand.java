package justfatlard.pandorical.client.ambience;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.List;
import java.util.Locale;
import java.util.ArrayList;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/**
 * One strand of the ambience, read from {@code assets/<namespace>/ambience/<name>.json}: a sound
 * any resource pack has, and how much of it the surroundings call for.
 *
 * <pre>{@code
 * {
 *   "family": "day",                       // wind, water, day, night, underground, strange; anything else is "added"
 *   "kind": "call",                        // "bed" loops; "call" now and then; "beat" steadily; "step", "jump", "land"
 *   "sound": "minecraft:entity.parrot.ambient",
 *   "volume": 0.18,
 *   "pitch": [1.4, 1.9],                   // one number, or a range picked from each time
 *   "amount": "outdoors * daylight * forest * (dawn ? 14 : 5)",
 *   "from": "bell",                        // optional: from the nearest bell, "self" the player, or "portal"
 *   "muffled": true,                       // optional: a call heard from indoors comes in quieter
 *   "who": "others",                       // optional, steps: other players' and mobs' footsteps, not the player's
 *   "subtitle": "Birdsong",                // optional: its subtitle, words or a translation key; none without
 *   "loudness": "value(\"mod:near\")",      // optional, not beds: each sound's volume times this, from 0 to 1
 *   "at": "minecraft:pointed_dripstone",   // with "from": "near" a block or block entity, "entity" a creature: sounds from the nearest
 *   "start": [0, 0.3], "length": 0.08,     // optional: seconds in it starts (or a range), and how long it lasts
 *   "attack": 0.1, "release": 0.3,         // optional: seconds it swells in and fades out over
 *   "treble": 0.5, "bass": 1,              // optional: the share of its treble and bass kept
 *   "offset": [x, y, z], "motion": [x, y, z], // optional: blocks it stands aside, blocks a second it moves
 *   "layers": [{ "sound": "...", "volume": 1, "pitch": 1, "delay": 0, ... }], // optional: sounds together, each shaped as above
 *   "pattern": [{ "delay": 0, "pitch": 1, "volume": 1, "offset": [x, y, z] }] // optional: the whole voice again at each step
 * }
 * }</pre>
 *
 * <p>A strand from a portal is asked about the portal's far side ({@link Surroundings#far}), and
 * sounds from the portal itself, a bed there included.
 *
 * <p>For a bed, {@code amount} is its share of {@code volume}, faded toward; for a call, how many
 * times a minute, at random; for a beat, how many times a minute, evenly; for a step, the chance
 * each footstep has of sounding it, and for a jump, a landing or a swing (the player's attack,
 * at nothing or at a creature) the chance that does, with
 * {@code self}, {@code sprinting}, {@code sneaking}, {@code armor}, {@code brushing},
 * {@code rained_on}, {@code fall}, {@code holding} and {@code wearing} the walker's. These may
 * borrow their sound: {@code "worn"}, one of the walker's armor pieces' own equip sound, quieter
 * the fewer they wear; {@code "brushed"}, the plant their legs pass through; {@code "ground"},
 * the block underfoot. So a mod's armor and plants sound as their makers meant. A pack replaces a strand by the same path, and silences one with {@code "amount": "0"}.
 */
public record Strand(Identifier id, Family family, Kind kind, @Nullable Identifier sound, @Nullable Borrowed borrowed,
        float volume, float lowPitch, float highPitch, Expression amount, From from, boolean muffled, Who who,
        net.minecraft.network.chat.@org.jspecify.annotations.Nullable Component subtitle, @org.jspecify.annotations.Nullable Expression loudness,
        @org.jspecify.annotations.Nullable String at, List<Layer> layers, List<Step> pattern) {

    /**
     * One sound in a strand's voice, played together with the others: its own sound (or the
     * strand's), its volume and pitch as shares of what was rolled for the call, how many ticks late
     * it comes, where in it it starts and how long it lasts in seconds, how long it swells in and
     * fades out, how much of its treble and bass it keeps, where it stands beside the call in
     * blocks, and how it moves in blocks a second.
     */
    public record Layer(@org.jspecify.annotations.Nullable Identifier sound, float volume, float pitch, int delay,
                        float startLow, float startHigh, float length, float attack, float release, float treble, float bass,
                        double dx, double dy, double dz, double mx, double my, double mz) {
        /** A layer as the JSON gives it, anything it leaves out as {@code base} has it: a strand's own shaping is its layers' default. */
        static Layer parse(JsonObject json, boolean top, Layer base) {
            float startLow = base.startLow(), startHigh = base.startHigh();
            JsonElement start = json.get("start");
            if (start instanceof JsonArray range) {
                startLow = range.get(0).getAsFloat();
                startHigh = range.get(1).getAsFloat();
            } else if (start != null) {
                startLow = startHigh = start.getAsFloat();
            }
            double[] offset = json.has("offset") ? triple(json.get("offset")) : new double[] {base.dx(), base.dy(), base.dz()};
            double[] motion = json.has("motion") ? triple(json.get("motion")) : new double[] {base.mx(), base.my(), base.mz()};
            return new Layer(!top && json.has("sound") ? Identifier.parse(json.get("sound").getAsString()) : null,
                !top && json.has("volume") ? json.get("volume").getAsFloat() : 1.0F,
                !top && json.has("pitch") ? json.get("pitch").getAsFloat() : 1.0F,
                !top && json.has("delay") ? json.get("delay").getAsInt() : 0,
                startLow, startHigh,
                json.has("length") ? json.get("length").getAsFloat() : base.length(),
                json.has("attack") ? json.get("attack").getAsFloat() : base.attack(),
                json.has("release") ? json.get("release").getAsFloat() : base.release(),
                json.has("treble") ? Math.clamp(json.get("treble").getAsFloat(), 0.0F, 1.0F) : base.treble(),
                json.has("bass") ? Math.clamp(json.get("bass").getAsFloat(), 0.0F, 1.0F) : base.bass(),
                offset[0], offset[1], offset[2], motion[0], motion[1], motion[2]);
        }

        static final Layer PLAIN = new Layer(null, 1, 1, 0, 0, 0, 0, 0, 0, 1, 1, 0, 0, 0, 0, 0, 0);
    }

    /** One beat of a strand's pattern: the whole voice again, so many ticks in, its pitch and volume shares of the call's, stood aside. */
    public record Step(int delay, float pitch, float volume, double dx, double dy, double dz) {
        static Step parse(JsonObject json) {
            double[] offset = triple(json.get("offset"));
            return new Step(json.has("delay") ? json.get("delay").getAsInt() : 0,
                json.has("pitch") ? json.get("pitch").getAsFloat() : 1.0F,
                json.has("volume") ? json.get("volume").getAsFloat() : 1.0F,
                offset[0], offset[1], offset[2]);
        }

        static final Step ONCE = new Step(0, 1, 1, 0, 0, 0);
    }

    private static double[] triple(@org.jspecify.annotations.Nullable JsonElement element) {
        if (!(element instanceof JsonArray array)) return new double[3];
        return new double[] {array.get(0).getAsDouble(), array.get(1).getAsDouble(), array.get(2).getAsDouble()};
    }

    /** Every sound this strand names, for a check that the game has each. */
    public List<Identifier> sounds() {
        List<Identifier> all = new ArrayList<>();
        if (sound != null) all.add(sound);
        for (Layer layer : layers) if (layer.sound() != null) all.add(layer.sound());
        return all;
    }

    public Strand {
        layers = List.copyOf(layers);
        pattern = List.copyOf(pattern);
    }


    /** Sounds that are not one sound, for strands that follow a walker. */
    public enum Borrowed {
        /** One of the walker's armor pieces' own equip sound. */
        WORN,
        /** The plant the walker's legs pass through, by its own hit sound. */
        BRUSHED,
        /** The block underfoot: its step sound, or on landing its fall sound. */
        GROUND
    }

    public enum Kind {
        BED, CALL, BEAT, STEP, JUMP, LAND, SWING;

        boolean walking() {
            return this == STEP || this == JUMP || this == LAND || this == SWING;
        }
    }

    /**
     * Where a strand sounds from: anywhere around the player, the nearest bell, the player, or the
     * nearest portal, its amount then worked out from what lies past it.
     */
    public enum From {
        AROUND, BELL, SELF, PORTAL, NEAR, ENTITY, FRAMED, PLACE,
        /** Around the listener outdoors; indoors or in a cave, from the nearest way out to the sky. */
        OUTSIDE;

        /** Whether a strand from here sounds from a real thing it names with {@code "at"}. */
        boolean anchored() {
            return this == NEAR || this == ENTITY || this == FRAMED || this == PLACE;
        }
    }

    /** Whose footsteps a step strand follows: the player's, or everyone else's nearby. */
    public enum Who { SELF, OTHERS }

    /** Plays a sound borrowed from the walker or the ground rather than one sound. */
    public boolean borrows() {
        return borrowed != null;
    }

    /** What the player can turn off on its own, each a setting. */
    public enum Family {
        WIND("wind", "Wind and leaves", "Wind in the open and up high, gusts, leaves rustling, grass in the breeze"),
        WATER("water", "Water and lava", "Rivers and shores, rain on the roof, lava lakes rumbling below"),
        DAY("day", "Wildlife by day", "Birds in woods and jungles, a dawn chorus, birdsong after rain, more where flowers grow"),
        NIGHT("night", "Wildlife by night", "Insects where fireflies sing and crops grow, foxes, wolves under a full moon, frogs"),
        UNDERGROUND("underground", "Underground", "Drips, a low rumble in the deep, bats, the deep dark, echoes in big caves"),
        STRANGE("strange", "Strange places", "The pale garden, frozen lands, the end"),
        VILLAGE("village", "Villages", "A bell at daybreak, when one is within earshot"),
        GEAR("gear", "Your gear", "Your armor as you move, a torch crackling in your hand, dripping after a swim, a heartbeat when hurt"),
        OTHERS("others", "Others' gear", "The armor of players and mobs walking nearby"),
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
        // A voice of layers may leave the strand's own sound out: the first layer's stands for it.
        String named = json.has("sound") ? json.get("sound").getAsString()
            : json.getAsJsonArray("layers").get(0).getAsJsonObject().get("sound").getAsString();
        Borrowed borrowed = null;
        for (Borrowed each : Borrowed.values()) if (each.name().toLowerCase(Locale.ROOT).equals(named)) borrowed = each;
        if (borrowed != null && !kind.walking()) throw new IllegalArgumentException("only a step, jump or land strand borrows its sound");
        Identifier sound = borrowed != null ? null : Identifier.parse(named);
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
        if (from == From.PLACE && json.has("at") && !Surroundings.PLACES.contains(json.get("at").getAsString())) {
            throw new IllegalArgumentException("a strand from \"place\" is at one of " + Surroundings.PLACES);
        }
        if (from.anchored() && !json.has("at")) {
            throw new IllegalArgumentException("a strand from \"" + from.name().toLowerCase(Locale.ROOT) + "\" names what it sounds from with \"at\"");
        }
        boolean muffled = json.has("muffled") && json.get("muffled").getAsBoolean();
        Who who = json.has("who") ? Who.valueOf(json.get("who").getAsString().toUpperCase(Locale.ROOT)) : Who.SELF;
        // A translation key or the words themselves: an untranslated key falls back to its own text.
        var subtitle = json.has("subtitle") ? net.minecraft.network.chat.Component.translatableWithFallback(
            json.get("subtitle").getAsString(), json.get("subtitle").getAsString()) : null;
        return new Strand(id, family, kind, sound, borrowed, volume, low, high, Expression.parse(json.get("amount").getAsString()), from, muffled, who, subtitle,
            json.has("loudness") ? Expression.parse(json.get("loudness").getAsString()) : null,
            json.has("at") ? json.get("at").getAsString() : null, layers(json), pattern(json));
    }

    private static List<Layer> layers(JsonObject json) {
        Layer own = Layer.parse(json, true, Layer.PLAIN);
        if (!json.has("layers")) return List.of(own);
        List<Layer> layers = new ArrayList<>();
        for (JsonElement each : json.getAsJsonArray("layers")) layers.add(Layer.parse(each.getAsJsonObject(), false, own));
        return layers;
    }

    private static List<Step> pattern(JsonObject json) {
        if (!json.has("pattern")) return List.of(Step.ONCE);
        List<Step> steps = new ArrayList<>();
        for (JsonElement each : json.getAsJsonArray("pattern")) steps.add(Step.parse(each.getAsJsonObject()));
        return steps;
    }
}
