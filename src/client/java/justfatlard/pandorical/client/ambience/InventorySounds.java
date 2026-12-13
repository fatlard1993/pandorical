package justfatlard.pandorical.client.ambience;

import justfatlard.pandorical.client.settings.ClientPrefs;
import justfatlard.pandorical.client.api.ClientSettingsApi;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.level.block.sounds.BlockSoundSet;
import org.jspecify.annotations.Nullable;

/**
 * Vanilla's own sounds for the inventory, which is silent: each item taps with what it is made of
 * as it is picked up, moved between slots, or taken in hand from the hotbar. Ingots clink, wool
 * thumps, glass rings, armor sounds as it does going on, books riffle. Items moved by a button
 * pressed on a screen, as a sort or dump button moves them, are heard too; a furnace finishing, a hopper
 * filling, another player at the same chest are not, since nobody here moved anything.
 */
public final class InventorySounds {
    private InventorySounds() {}

    private static final String KEY = "inventory_sounds";
    private static final TagKey<Item> INGOTS = tag("c", "ingots");
    private static final TagKey<Item> NUGGETS = tag("c", "nuggets");
    private static final TagKey<Item> GEMS = tag("c", "gems");
    private static final TagKey<Item> DYES = tag("c", "dyes");

    private static @Nullable Boolean on;
    private static int selected = -1;
    private static int[] counts = new int[0];
    private static Item[] items = new Item[0];
    private static int taps;

    /** Ticks a button's moves are waited for after it is pressed: the server's answer is a round trip away. */
    private static final int ANSWER = 20;
    private static int menuId = -1;
    private static int pressed;
    private static int[] slotCounts = new int[0];
    private static Item[] slotItems = new Item[0];

    /** On Pandorical's page, under the heading {@link justfatlard.pandorical.client.settings.PandoricalPage} has open. */
    public static void settings(ClientSettingsApi.Group group) {
        group.toggle(KEY, "Inventory sounds",
                "Items tap with what they are made of as you pick them up, move them about and take them in hand, in vanilla's own sounds",
                InventorySounds::on, InventorySounds::setOn)
            .defaultsTo(false);
    }

    public static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(InventorySounds::tick);
    }

    /** Taken in hand from the hotbar, and picked up: noticed by the inventory changing, which every way in to it does. */
    private static void tick(Minecraft client) {
        if (client.player == null || !on()) {
            selected = -1;
            counts = new int[0];
            return;
        }
        Inventory inventory = client.player.getInventory();
        int now = inventory.getSelectedSlot();
        if (selected >= 0 && now != selected) tap(inventory.getSelectedItem(), 0.2F, 1.25F);
        selected = now;

        // Picked up only counts with no screen open: a screen's own moves are clicks, heard as such.
        boolean watching = counts.length == inventory.getContainerSize() && client.gui.screen() == null;
        if (counts.length != inventory.getContainerSize()) {
            counts = new int[inventory.getContainerSize()];
            items = new Item[counts.length];
        }
        boolean heard = false;
        for (int i = 0; i < counts.length; i++) {
            ItemStack stack = inventory.getItem(i);
            Item item = stack.isEmpty() ? null : stack.getItem();
            if (watching && !heard && item != null && (item != items[i] || stack.getCount() > counts[i])) {
                tap(stack, 0.3F, 1.0F);
                heard = true;
            }
            counts[i] = stack.getCount();
            items[i] = item;
        }
        screenMoves(client);
    }

    /**
     * Items moved in an open screen by a button just pressed: a mod's sort, dump or empty, done on the
     * server. One tap for the lot, in the item that moved most. Every other change goes unheard, and the
     * creative screen is left out: its grid changes as it scrolls.
     */
    private static void screenMoves(Minecraft client) {
        if (!(client.gui.screen() instanceof AbstractContainerScreen<?>) || client.gui.screen() instanceof CreativeModeInventoryScreen) {
            menuId = -1;
            pressed = 0;
            return;
        }
        AbstractContainerMenu menu = client.player.containerMenu;
        int size = menu.slots.size();
        if (menu.containerId != menuId || slotCounts.length != size) {
            menuId = menu.containerId;
            slotCounts = new int[size];
            slotItems = new Item[size];
        }
        ItemStack moved = null;
        int most = 0;
        for (int i = 0; i < size; i++) {
            ItemStack stack = menu.slots.get(i).getItem();
            Item item = stack.isEmpty() ? null : stack.getItem();
            int change = item != slotItems[i] ? stack.getCount() : Math.abs(stack.getCount() - slotCounts[i]);
            if (item != null && change > most) {
                most = change;
                moved = stack;
            }
            slotCounts[i] = stack.getCount();
            slotItems[i] = item;
        }
        if (pressed > 0) pressed--;
        if (pressed > 0 && moved != null) {
            tap(moved, 0.35F, 1.0F);
            pressed = 0;
        }
    }

    /** A button on a screen pressed, whose moves the server will answer with. */
    public static void pressed() {
        pressed = ANSWER;
    }

    /** A slot clicked in any screen: the item picked up, or the one put down. */
    public static void clicked(@Nullable ItemStack inSlot) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || !on()) return;
        ItemStack carried = client.player.containerMenu.getCarried();
        pressed = 0;
        tap(carried.isEmpty() ? inSlot : carried, 0.3F, 1.1F);
    }

    private static void tap(@Nullable ItemStack stack, float volume, float pitch) {
        if (stack == null || stack.isEmpty()) return;
        Minecraft client = Minecraft.getInstance();
        Identifier sound = null;
        float loud = volume, high = pitch;

        Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
        if (equippable != null && equippable.equipSound().isPresent()) {
            sound = equippable.equipSound().get().value().location();
            loud *= 0.6F;
        } else if (stack.getItem() instanceof BlockItem block && client.level != null) {
            BlockSoundSet sounds = block.getBlock().defaultBlockState().getSounds(client.level);
            sound = sounds.placeSound().or(sounds::hitSound).map(s -> s.value().location()).orElse(null);
            loud *= sounds.volume() * 0.7F;
            high *= sounds.pitch() * 1.15F;
        } else if (stack.is(INGOTS) || stack.is(NUGGETS)) {
            sound = vanilla("block.chain.step");
            high *= stack.is(NUGGETS) ? 1.9F : 1.5F;
        } else if (stack.is(GEMS)) {
            sound = vanilla("block.amethyst_block.hit");
            high *= 1.3F;
        } else if (stack.is(ItemTags.BOOKSHELF_BOOKS) || stack.has(DataComponents.WRITTEN_BOOK_CONTENT)) {
            sound = vanilla("item.book.page_turn");
        } else if (stack.has(DataComponents.FOOD)) {
            sound = vanilla("block.wool.step");
            high *= 1.4F;
            loud *= 0.6F;
        } else if (stack.has(DataComponents.POTION_CONTENTS)) {
            sound = vanilla("item.bottle.fill");
            high *= 1.4F;
            loud *= 0.5F;
        } else if (stack.has(DataComponents.TOOL) || stack.has(DataComponents.WEAPON)) {
            sound = vanilla("item.armor.equip_iron");
            high *= 1.2F;
            loud *= 0.6F;
        } else if (stack.is(DYES)) {
            sound = vanilla("item.bundle.insert");
            high *= 1.5F;
        }
        if (sound == null) sound = vanilla("item.bundle.insert");
        client.getSoundManager().play(AmbienceSound.Voice.plain(null, sound, SoundSource.PLAYERS, loud,
            high * (0.95F + client.player.getRandom().nextFloat() * 0.1F), 0, SoundInstance.Attenuation.NONE, 0, 0, 0, true));
        taps++;
    }

    private static Identifier vanilla(String path) {
        return Identifier.withDefaultNamespace(path);
    }

    private static TagKey<Item> tag(String namespace, String path) {
        return TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath(namespace, path));
    }

    /** How many taps have played: for the tests. */
    public static int taps() {
        return taps;
    }

    public static boolean on() {
        if (on == null) on = ClientPrefs.getBoolean(KEY, false);
        return on;
    }

    private static void setOn(boolean value) {
        on = value;
        ClientPrefs.set(KEY, value);
    }
}
