package justfatlard.pandorical.api;

import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;

import java.util.function.BiConsumer;
import java.util.function.BiPredicate;

/**
 * Buttons on the game's own container screens: a cartography table's, a furnace's. The player's
 * inventory has its own, on {@link PlayerInventoryApi}.
 */
public interface MenuButtonApi {
    /** How large each is drawn, for placing it: the size of the game's recipe book button. */
    int WIDTH = 20;
    int HEIGHT = 18;

    /**
     * @param item    the id of the item drawn on it
     * @param name    its tooltip, and what the narrator reads
     * @param x       from the panel's left edge
     * @param y       from the panel's top edge
     * @param offered asked each time the menu opens, and again when the button is pressed
     * @param pressed with the menu still open; a screen opened here should follow
     *                {@link ServerPlayer#closeContainer}, which hands back what was left in the menu
     */
    record MenuButton(Identifier id, String item, String name, int x, int y,
                      BiPredicate<ServerPlayer, AbstractContainerMenu> offered,
                      BiConsumer<ServerPlayer, AbstractContainerMenu> pressed) {}

    /** Call at init, once a button. Clients without Pandorical, or older than 15.63, see no button. */
    void add(MenuType<?> menu, MenuButton button);
}
