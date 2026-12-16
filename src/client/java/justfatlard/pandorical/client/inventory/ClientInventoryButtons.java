package justfatlard.pandorical.client.inventory;

import justfatlard.pandorical.protocol.InventoryButtonC2S;
import justfatlard.pandorical.protocol.InventoryButtonsS2C;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

import java.util.List;

/** Inventory screen buttons the server declared; drawn by {@code InventoryScreenMixin}. */
@Environment(EnvType.CLIENT)
public final class ClientInventoryButtons {
    private ClientInventoryButtons() {}

    private static volatile List<InventoryButtonsS2C.Button> buttons = List.of();

    public static void set(List<InventoryButtonsS2C.Button> declared) {
        buttons = List.copyOf(declared);
    }

    private static volatile java.util.Map<String, String> names = java.util.Map.of();

    public static void name(List<justfatlard.pandorical.protocol.InventoryButtonNamesS2C.Name> given) {
        java.util.Map<String, String> byKey = new java.util.HashMap<>();
        for (var name : given) byKey.put(name.namespace() + "/" + name.id(), name.name());
        names = java.util.Map.copyOf(byKey);
    }

    /** What the server calls a button, or null when it named it nothing. */
    public static String nameOf(InventoryButtonsS2C.Button button) {
        return names.get(button.namespace() + "/" + button.id());
    }

    public static void clear() {
        buttons = List.of();
        names = java.util.Map.of();
    }

    public static List<InventoryButtonsS2C.Button> all() {
        return buttons;
    }

    public static void press(InventoryButtonsS2C.Button button) {
        justfatlard.pandorical.client.ambience.InventorySounds.pressed();
        ClientPlayNetworking.send(new InventoryButtonC2S(button.namespace(), button.id()));
    }
}
