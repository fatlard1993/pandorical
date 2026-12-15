package justfatlard.pandorical.api;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Per-player settings, shown on one screen with a section per mod: from the options menu on a
 * Pandorical client, or {@code /pandorical settings} on any.
 */
public interface SettingsApi {

    /** Call once, at init. */
    Group group(String modId, String modName);

    /**
     * Settings with one value for the whole server, shown to ops alone. Unbacked values are kept
     * by Pandorical on the overworld. Keys must not repeat a key of the mod's per-player group.
     */
    Group serverGroup(String modId, String modName);

    /** For a player with a Pandorical client. */
    void open(ServerPlayer player);

    interface Group {
        Setting<Boolean> toggle(String key, String label, boolean fallback);

        /** Options in the order given, each with the label shown for it. */
        Setting<String> choice(String key, String label, Map<String, String> options, String fallback);

        /**
         * A choice that also shows what the chosen option looks like.
         *
         * <p>{@code preview} is given the current value and returns the texture to draw beside
         * the control, as a full resource path with its extension, or null to draw nothing. For a
         * setting whose options are shapes rather than words, the name is the worse half of the
         * answer: "brackets round" and "brackets" are two labels and one glance.
         *
         * <p>The texture is stretched to a square, so a tall sprite is squeezed to fit.
         */
        Setting<String> choice(String key, String label, Map<String, String> options, String fallback,
                java.util.function.Function<String, String> preview);

        Setting<Integer> number(String key, String label, int min, int max, int step, int fallback);

        /**
         * A number with a fractional part. It is shown with as many decimal places as {@code step}
         * has, and typed values are rounded to the nearest step.
         */
        Setting<Double> decimal(String key, String label, double min, double max, double step, double fallback);

        /** Free text up to {@code maxLength} characters; {@link Setting#check} refuses what the mod cannot use. */
        Setting<String> text(String key, String label, int maxLength, String fallback);

        /**
         * A colour, as ARGB. With {@code alpha} false the colour is always opaque and only its RGB
         * is edited; with it true the player sets the transparency too.
         */
        Setting<Integer> color(String key, String label, boolean alpha, int fallback);

        /**
         * Entries the player adds, edits and removes, each up to {@code maxLength} characters.
         * {@link Setting#check} sees the whole list, so it can refuse a duplicate as well as a bad entry.
         */
        Setting<List<String>> strings(String key, String label, int maxLength, List<String> fallback);

        /**
         * A heading. Settings declared after it sit under it until the next section; with
         * {@code collapsed} the section starts folded, and each player opens it for themselves.
         */
        Group section(String title, String description, boolean collapsed);

        default Group section(String title) {
            return section(title, null, false);
        }

        /** A paragraph on the page, between the settings declared before and after it. */
        Group note(String text);

        /**
         * The player's own entries, each with a button that removes it; adding is the mod's.
         * {@code entries} maps id to shown name, and {@code remove} is told the id pressed.
         * {@code set(player, id)} removes the same way; {@code get} is the ids, joined.
         */
        Setting<String> list(String key, String label, Function<ServerPlayer, Map<String, String>> entries,
                BiConsumer<ServerPlayer, String> remove);

        /**
         * As {@link #list(String, String, Function, BiConsumer)}, for removing what can't be put
         * back: a row's button acts on its second press running, and reads {@code confirm} once
         * the first has armed it. Any other press on the page disarms it. A typed command or
         * {@code set} still removes at once.
         */
        Setting<String> list(String key, String label, Function<ServerPlayer, Map<String, String>> entries,
                BiConsumer<ServerPlayer, String> remove, String confirm);
    }

    interface Setting<T> {
        T get(ServerPlayer player);

        /**
         * A server setting's value with nobody to read it through: chunk generation, a timer, a
         * server with no one on. Throws for a per-player setting or one backed by the mod's own
         * store, which only a player can answer.
         */
        T get(MinecraftServer server);

        /** Stores the value and tells the listeners, the same as a change from the screen. */
        void set(ServerPlayer player, T value);

        Setting<T> onChange(BiConsumer<ServerPlayer, T> listener);

        /** A line under the label. */
        Setting<T> describe(String description);

        /** Keep the value in the mod's own store rather than Pandorical's. */
        Setting<T> backedBy(Function<ServerPlayer, T> getter, BiConsumer<ServerPlayer, T> setter);

        /**
         * Show the setting only while this holds for the player looking; several conditions must
         * all hold. A hidden setting is not counted, not listed, and refused from the command.
         */
        Setting<T> shownWhen(Predicate<ServerPlayer> condition);

        /** Show the setting only when another mod is installed on the server. */
        Setting<T> shownWith(String modId);

        /** Show the setting only while another setting, declared before it, has this value. */
        <V> Setting<T> shownWhen(Setting<V> other, V value);

        /**
         * Show the setting but leave it unchangeable while this does not hold; several conditions
         * must all hold. For a setting that means nothing until another is set, where hiding it
         * would leave the player not knowing it exists.
         */
        Setting<T> enabledWhen(Predicate<ServerPlayer> condition);

        /** Changeable only while another setting, declared before it, has this value. */
        <V> Setting<T> enabledWhen(Setting<V> other, V value);

        /**
         * Refuse a value a player gives. {@code problem} returns why the value will not do, said to
         * the player as it stands, or null to take it. Only what a player enters is checked;
         * {@link #set} from code is not.
         */
        Setting<T> check(Function<T, String> problem);

        /** The change takes effect at the next restart: the page says so, and so does the change. */
        Setting<T> requiresRestart();

        /** The value a player has before changing anything, and the one {@link #reset} puts back. */
        T fallback();

        /** Back to {@link #fallback()}, telling the listeners as {@link #set} does. */
        default void reset(ServerPlayer player) {
            set(player, fallback());
        }
    }
}
