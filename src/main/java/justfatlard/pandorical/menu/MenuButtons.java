package justfatlard.pandorical.menu;

import justfatlard.pandorical.Pandorical;
import justfatlard.pandorical.api.MenuButtonApi;
import justfatlard.pandorical.protocol.MenuButtonC2S;
import justfatlard.pandorical.protocol.MenuButtonsS2C;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/** See {@link MenuButtonApi}. Which buttons a menu has is worked out as it opens; nothing is kept per player. */
public final class MenuButtons implements MenuButtonApi {
    public static final MenuButtons INSTANCE = new MenuButtons();

    private final Map<MenuType<?>, List<MenuButton>> buttons = new ConcurrentHashMap<>();

    private MenuButtons() {}

    @Override
    public void add(MenuType<?> menu, MenuButton button) {
        buttons.computeIfAbsent(menu, type -> new CopyOnWriteArrayList<>()).add(button);
    }

    /** The client has been told to open this menu. */
    public void opened(ServerPlayer player, AbstractContainerMenu menu) {
        if (buttons.isEmpty() || !ServerPlayNetworking.canSend(player, MenuButtonsS2C.TYPE)) return;
        List<MenuButtonsS2C.Button> offered = new ArrayList<>();
        for (MenuButton button : of(menu)) {
            if (!offers(button, player, menu)) continue;
            offered.add(new MenuButtonsS2C.Button(button.id().toString(), button.item(), button.name(), button.x(), button.y()));
        }
        if (!offered.isEmpty()) ServerPlayNetworking.send(player, new MenuButtonsS2C(menu.containerId, offered));
    }

    /** A press counts only for the menu still open and a button it still offers: the client is not taken at its word. */
    public void pressed(ServerPlayer player, MenuButtonC2S press) {
        AbstractContainerMenu menu = player.containerMenu;
        if (menu.containerId != press.containerId() || !menu.stillValid(player)) return;
        for (MenuButton button : of(menu)) {
            if (!button.id().toString().equals(press.id()) || !offers(button, player, menu)) continue;
            button.pressed().accept(player, menu);
            return;
        }
    }

    private static boolean offers(MenuButton button, ServerPlayer player, AbstractContainerMenu menu) {
        try {
            return button.offered().test(player, menu);
        } catch (RuntimeException e) {
            Pandorical.LOGGER.error("Whether to offer the menu button {} could not be asked", button.id(), e);
            return false;
        }
    }

    private List<MenuButton> of(AbstractContainerMenu menu) {
        MenuType<?> type;
        try {
            type = menu.getType();
        } catch (UnsupportedOperationException none) {
            // The player's own inventory and an animal's have no type, and say so by throwing
            return List.of();
        }
        return type == null ? List.of() : buttons.getOrDefault(type, List.of());
    }
}
