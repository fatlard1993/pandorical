package justfatlard.pandorical.api;

import java.util.Map;
import java.util.Set;

import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

/**
 * Screens written as data rather than code: a JSON file at
 * {@code data/<namespace>/pandorical/screens/<path>.json}, in a datapack or a mod's own jar, named
 * {@code <namespace>:<path>}. A golem's or an NPC's program opens one with {@code show}; any mod can
 * open one here.
 *
 * <pre>
 * {
 *   "title": "The Forge", "width": 200, "height": 110,
 *   "components": [
 *     {"id": "bg", "type": "panel", "x": 0, "y": 0, "w": 200, "h": 110, "props": {"border": "beveled"}},
 *     {"id": "hello", "type": "text", "x": 10, "y": 10, "props": {"text": "Welcome, {clicker}. {worker} can mend that."}},
 *     {"id": "mend", "type": "button", "x": 10, "y": 80, "w": 85, "h": 20, "props": {"label": "Mend it"}},
 *     {"id": "leave", "type": "button", "x": 105, "y": 80, "w": 85, "h": 20, "props": {"label": "Not now"}}
 *   ]
 * }
 * </pre>
 *
 * <p>The components are the ones every Pandorical screen is made of (see {@link ComponentType}), each
 * with an {@code id}, a {@code type}, a place and size ({@code x}, {@code y}, {@code w}, {@code h}),
 * {@code props} as {@link ComponentBuilder#prop} takes them, and {@code children} for a panel's. Ones
 * that need a container behind them (slots, inventory grids) are not for a data screen. Words in
 * braces are filled in as the screen opens: {@code {clicker}} with the player's name, and whatever else
 * the caller passes. A button pressed closes the screen and says which; closing it, leaving, or another
 * screen taking its place says none. Read again whenever datapacks are.
 */
public interface ScreenFileApi {

    /** What became of a screen shown: the id of the button pressed, or null for none. */
    @FunctionalInterface
    interface Pressed {
        void pressed(ServerPlayer player, @Nullable String button);
    }

    /** Every screen read, by id. */
    Set<Identifier> ids();

    boolean exists(Identifier id);

    /**
     * Opens the screen for the player, its words filled in. False, with nothing opened, for a screen
     * nobody wrote or a player whose client draws no Pandorical screens.
     */
    boolean show(ServerPlayer player, Identifier id, Map<String, String> words, Pressed pressed);

    /** Takes the player's shown screen down, as if closed. No-op without one. */
    void close(ServerPlayer player);
}
