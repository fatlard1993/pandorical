package justfatlard.pandorical.api;

import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Extra slots and buttons in the vanilla inventory screen. The slots are real container slots,
 * synced by vanilla. Shift-click treats them as equipment: an item from the pack or hotbar goes,
 * one at a time, into the first empty slot whose validator takes it.
 *
 * <p>Slot contents persist across restarts and are carried across death: a mod that takes them
 * on death empties the slots itself.
 */
public interface PlayerInventoryApi {

    /**
     * The {@code ServerPlayerEvents.AFTER_RESPAWN} phase from which the reborn player's slots are
     * current. Fabric carries the attachment across from a listener in the default phase, so a
     * slot written before that is overwritten with the dead player's: write in a phase after this.
     */
    Identifier RESPAWN_PHASE = Identifier.fromNamespaceAndPath("pandorical", "extra_slots");

    /**
     * @param slotIndex        unique index within this namespace's slot group (0-based)
     * @param screenX          x pixel position on the vanilla inventory screen (176x166 coordinate space)
     * @param screenY          y pixel position on the vanilla inventory screen
     * @param backgroundSprite sprite id drawn instead of the grey beveled background, or {@code null}
     */
    record SlotEntry(int slotIndex, int screenX, int screenY, Predicate<ItemStack> validator,
                     @Nullable String backgroundSprite) {

        public SlotEntry(int slotIndex, int screenX, int screenY, Predicate<ItemStack> validator) {
            this(slotIndex, screenX, screenY, validator, null);
        }
    }

    record SlotRegistration(Identifier namespace, List<SlotEntry> slots) {}

    /**
     * Call during server initialisation, before any player connects: registrations reach clients
     * in the handshake.
     *
     * @param namespace the storage key in player data
     * @param slots     ordered by {@link SlotEntry#slotIndex()}
     */
    void registerSlots(Identifier namespace, List<SlotEntry> slots);

    /** In registration order. */
    List<SlotRegistration> registeredSlots();

    /** Never null: {@link ItemStack#EMPTY} for an empty or unknown slot. */
    ItemStack getSlot(ServerPlayer player, Identifier namespace, int slotIndex);

    /**
     * Tells {@link #onSlotChange} listeners too. A listener writing back into the slot it was
     * just told about is ignored rather than looped.
     */
    void setSlot(ServerPlayer player, Identifier namespace, int slotIndex, ItemStack stack);

    /** Called on the server after any change to the namespace's slots, listeners in order. */
    void onSlotChange(Identifier namespace, BiConsumer<ServerPlayer, SlotChangeEvent> handler);

    /**
     * Put a button on the player's own inventory screen.
     *
     * @param x     offset from the inventory panel's top-left corner, in gui pixels
     * @param size  width and height; buttons here are square
     * @param glyph a character, or anything with a colon as a GUI atlas sprite id filling the
     *              face, e.g. {@code "mymod:icon_sort"} for
     *              {@code assets/mymod/textures/gui/sprites/icon_sort.png}
     */
    void registerButton(Identifier namespace, String id, int x, int y, int size, String glyph);

    /**
     * What a registered button is called: read by the narrator when Tab lands on it, and shown as
     * its tooltip. A button that is only a picture has nothing else to be known by. A client too
     * old for names shows the button unnamed.
     */
    void nameButton(Identifier namespace, String id, String name);

    /**
     * What one player's button is called now, as {@link #setButtonGlyph} changes its face: for a
     * switch, a name that says its state. Forgotten on disconnect.
     */
    void setButtonName(ServerPlayer player, Identifier namespace, String id, String name);

    void onButton(Identifier namespace, String id, Consumer<ServerPlayer> handler);

    /**
     * Change what one player sees on a button, e.g. to show a switch's state. Takes effect on an
     * open screen; a client too old for it keeps the registered glyph. Forgotten on disconnect,
     * so set it again each session.
     */
    void setButtonGlyph(ServerPlayer player, Identifier namespace, String id, String glyph);

    record SlotChangeEvent(int slotIndex, ItemStack newStack) {}
}
