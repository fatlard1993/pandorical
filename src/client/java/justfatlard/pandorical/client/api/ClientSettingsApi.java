package justfatlard.pandorical.client.api;

import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Mod menu settings for a client-only mod, as {@code PandoricalApi.settings()} is for a server
 * mod. Declare once at client init; each setting is a getter and setter over the mod's own value.
 */
public interface ClientSettingsApi {
    Group group(String modId, String modName);

    /** Call when a value changed outside the menu, such as from a config file. */
    void changed();

    interface Group {
        Group toggle(String key, String label, String description, Supplier<Boolean> get, Consumer<Boolean> set);

        Group choice(String key, String label, String description, Map<String, String> options,
                Supplier<String> get, Consumer<String> set);

        /**
         * A choice whose options are shapes, with the picture for each drawn beside the control.
         *
         * <p>{@code previews} maps option id to a full resource path with its extension. A server
         * too old to have asked for them ignores them and draws the names alone, so declaring
         * them costs nothing on one.
         */
        Group choice(String key, String label, String description, Map<String, String> options,
                Map<String, String> previews, Supplier<String> get, Consumer<String> set);

        Group number(String key, String label, String description, int min, int max, int step,
                Supplier<Integer> get, Consumer<Integer> set);

        /** A number with a fractional part, shown with as many decimal places as {@code step} has. */
        Group decimal(String key, String label, String description, double min, double max, double step,
                Supplier<Double> get, Consumer<Double> set);

        /** Free text up to {@code maxLength} characters. */
        Group text(String key, String label, String description, int maxLength,
                Supplier<String> get, Consumer<String> set);

        /** A colour as ARGB; with {@code alpha} false it is always opaque and only its RGB is edited. */
        Group color(String key, String label, String description, boolean alpha,
                Supplier<Integer> get, Consumer<Integer> set);

        /** Entries the player adds, edits and removes, each up to {@code maxLength} characters. */
        Group strings(String key, String label, String description, int maxLength,
                Supplier<List<String>> get, Consumer<List<String>> set);

        /** A heading for the settings declared after it, until the next; {@code collapsed} starts it folded. */
        Group section(String title, String description, boolean collapsed);

        default Group section(String title) {
            return section(title, null, false);
        }

        /** A paragraph on the page, between the settings declared before and after it. */
        Group note(String text);

        /**
         * The default of the setting declared last, which a reset puts back. Of the setting's own
         * type: a Boolean for a toggle, a List of String for a list. A setting given none has no
         * reset, since whatever it held when declared need not be its default.
         */
        <T> Group defaultsTo(T value);

        /**
         * Refuse a value a player gives the setting declared last: {@code problem} returns why, said
         * as it stands, or null to take it. Its argument is of the setting's own type.
         */
        <T> Group check(Function<T, String> problem);

        /** The setting declared last takes effect at the next restart of the game. */
        Group restart();

        /**
         * The setting declared last can be changed only while this holds; it is asked whenever the
         * page is sent, and again after any of the mod's settings changes.
         */
        Group enabledWhen(BooleanSupplier condition);
    }
}
