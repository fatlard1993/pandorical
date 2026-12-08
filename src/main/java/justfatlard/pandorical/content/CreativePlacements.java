package justfatlard.pandorical.content;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import justfatlard.pandorical.protocol.CreativePlacementsConfigS2C.Entry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.ItemStack;

/** Where the server's own creative tabs put the items it syncs, for a client that has none of the mods. */
public final class CreativePlacements {
    private CreativePlacements() {}

    /**
     * Each synced item in each tab, after the nearest item before it that the client is sure to
     * have: vanilla's, or a synced item placed ahead of it. An item of a mod the client lacks and
     * the server does not sync is never there to come after, so it is passed over. An item listed
     * more than once in a tab, as one with variants is, is placed where it first comes.
     *
     * @param tabs every category tab's items in order, by tab id
     */
    public static List<Entry> plan(Map<String, List<String>> tabs, Set<String> synced) {
        List<Entry> out = new ArrayList<>();
        for (var tab : tabs.entrySet()) {
            String after = "";
            Set<String> placed = new HashSet<>();
            for (String item : tab.getValue()) {
                if (synced.contains(item)) {
                    if (!placed.add(item)) continue;
                    out.add(new Entry(tab.getKey(), item, after));
                    after = item;
                } else if (item.startsWith("minecraft:")) {
                    after = item;
                }
            }
        }
        return out;
    }

    /** {@link #plan} over the server's category tabs, filled as a client fills them. */
    public static List<Entry> fromServer(MinecraftServer server, Set<String> synced) {
        CreativeModeTabs.tryRebuildTabContents(server.getWorldData().enabledFeatures(), true, server.registryAccess());
        Map<String, List<String>> tabs = new LinkedHashMap<>();
        for (CreativeModeTab tab : CreativeModeTabs.allTabs()) {
            if (tab.getType() != CreativeModeTab.Type.CATEGORY) continue;
            var key = BuiltInRegistries.CREATIVE_MODE_TAB.getKey(tab);
            if (key == null) continue;
            List<String> items = new ArrayList<>();
            for (ItemStack stack : tab.getDisplayItems()) items.add(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
            tabs.put(key.toString(), items);
        }
        return plan(tabs, synced);
    }
}
