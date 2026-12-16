package justfatlard.pandorical.api;

import java.util.List;

/**
 * Buttons and menus a server offers a player the first time they join.
 *
 * <p>Action menus are the player's own grids, kept on their machine and edited from the mods menu.
 * Until now every one of them had to be built by hand, button by button, by somebody who already
 * knew what the server offered - which is exactly the person who does not need a menu. This is how
 * a mod says what belongs on one.
 *
 * <p>Everything declared here is also listed in the editor's "Add what this server offers", for
 * the life of the connection, so a player can put one into a menu of their own long after the
 * first join - which makes a promoted button worth declaring even for a mod that wants no menu.
 *
 * <p>Rebuilt from scratch on every join and gone when the player leaves. A suggested menu is the
 * server's: the player can give it a key but cannot edit it, and the menus they build themselves
 * are never touched from here.
 *
 * <p>Call during server-side mod initialisation, before any player connects: suggestions are
 * assembled and pushed at the handshake, like keybind declarations.
 */
public interface ActionMenuApi {

    /**
     * @param icon       an item id drawn on the button, e.g. {@code minecraft:firework_rocket}; or
     *                   {@code sprite:} and a GUI sprite's id, e.g. {@code sprite:mymod:emote/love} for
     *                   {@code assets/mymod/textures/gui/sprites/emote/love.png}, which Pandorical sends
     *                   with the mod's assets
     * @param label      the word under it; keep it to a word or two
     * @param command    what it runs, with or without the leading slash; empty for a key button
     * @param keyMapping the key it presses, e.g. {@code key.advancements}; empty for a command
     */
    record Button(String icon, String label, String command, String keyMapping) {

        /**
         * A button that runs a command, as if the player had typed it.
         *
         * <p>A command for somebody names them with a placeholder, and the button asks who first,
         * by face, from everybody else online: {@code {player}} picks one and runs the command for
         * them, e.g. {@code "tpme ask {player}"}; {@code {players}} ticks several and runs it once
         * for each, e.g. {@code "chest-lock share {players}"}.
         */
        public static Button runs(String icon, String label, String command) {
            return new Button(icon, label, command, "");
        }

        /**
         * A button that presses a key, by its mapping name.
         *
         * <p>Only worth it for a key that opens something. A key the game reads while it is held -
         * the player list, sneak, sprint - is pressed for a couple of ticks and let go, which on
         * those reads as a flicker rather than an action.
         */
        public static Button presses(String icon, String label, String keyMapping) {
            return new Button(icon, label, "", keyMapping);
        }
    }

    /**
     * A button on the server's own menu, beside the ones every claimed keybind already gets.
     *
     * <p>For a command worth reaching for without typing. A command nobody would bind a key to is
     * a command nobody wants on a button either.
     */
    void suggestButton(Button button);

    /**
     * A button on the first page the menu key opens, beside the menus themselves rather than a page
     * down inside the server's.
     *
     * <p>For the one thing a mod is the way into, that a player would otherwise open the menus to
     * look for every time. Everything a server puts here crowds out its menus, so a mod has one at
     * most, and most mods none.
     */
    void suggestTopButton(Button button);

    /**
     * A menu of this mod's own, for when a mod has more to offer than one button.
     *
     * @param id      how the client remembers having been offered this; namespace it, and never
     *                change it, or every player is offered the menu again as though it were new
     * @param name    what it is called when it arrives
     * @param buttons in the order they should sit in the grid, at most 64
     */
    void suggestMenu(String id, String name, List<Button> buttons);

    /**
     * A menu of this mod's own that leads the first page, ahead of every other menu.
     *
     * <p>For the mod a player opens the menus to reach, whose way in is more than one button. The
     * rest of the first page is in order of name, so this is the only way to sit at its head; a
     * mod has one at most, and most mods none.
     *
     * <p>An older Pandorical has no such method; a mod that runs on one catches the
     * {@link NoSuchMethodError} and calls {@link #suggestMenu} instead.
     */
    void suggestTopMenu(String id, String name, List<Button> buttons);

    /**
     * Put one of this mod's keybinds on the server's menu.
     *
     * <p>Only worth doing for a key somebody might not have bound, or might not remember they
     * have: an action menu is for the corners of the game, and a key you press constantly is
     * already faster than any menu. Every claimed keybind is on the Keys menu, for a player with
     * no key for it, such as one on a controller; this puts it on the server's menu as well, and
     * gives it its icon in both.
     *
     * @param keybindId the id passed to {@link KeybindApi#register}
     * @param icon      an item id drawn on the button
     */
    void promoteKeybind(String keybindId, String icon);
}
