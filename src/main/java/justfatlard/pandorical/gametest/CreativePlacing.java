package justfatlard.pandorical.gametest;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;

/**
 * Where a mod's items sit in the creative tabs: beside their vanilla kin, not in a tab of their
 * own or tacked onto the end of one.
 *
 * <pre>{@code
 * CreativePlacing.check(session, MOD_ID)
 *     .after(CreativeModeTabs.REDSTONE_BLOCKS, Items.ACTIVATOR_RAIL, WOODEN_RAIL, COPPER_RAIL)
 *     .verify();
 * }</pre>
 *
 * <p>The tabs are filled on the server thread as a client fills them, so each mod's own
 * additions run. {@link #verify} also fails a mod that registers a creative tab of its own.
 */
public final class CreativePlacing {
	private final Smoke.Session session;
	private final String namespace;
	private final List<String> failures = new ArrayList<>();

	private CreativePlacing(Smoke.Session session, String namespace) {
		this.session = session;
		this.namespace = namespace;
	}

	/** Checks for the mod whose registry namespace is {@code namespace}. */
	public static CreativePlacing check(Smoke.Session session, String namespace) {
		CreativePlacing placing = new CreativePlacing(session, namespace);
		session.onServer(server -> CreativeModeTabs.tryRebuildTabContents(server.getWorldData().enabledFeatures(), true, server.registryAccess()));
		return placing;
	}

	/**
	 * {@code ours} straight after the last {@code before} in {@code tab}, in that order, with
	 * nothing between but other mods' items: two mods that both put a block after the loom share
	 * the spot, and in a client with both loaded one of them comes second.
	 */
	public CreativePlacing after(ResourceKey<CreativeModeTab> tab, ItemLike before, ItemLike... ours) {
		session.onServer(server -> {
			List<Item> shown = BuiltInRegistries.CREATIVE_MODE_TAB.getValueOrThrow(tab).getDisplayItems().stream().map(ItemStack::getItem).toList();
			// The last of it, as Fabric's insertAfter finds it: a painting, say, is followed by its variants
			int at = shown.lastIndexOf(before.asItem());
			if (at < 0) {
				failures.add(name(before) + " is not in " + tab.identifier().getPath() + " to come after");
				return;
			}
			int want = at + 1;
			for (int k = 0; k < ours.length; k++) {
				while (want < shown.size() && shown.get(want) != ours[k].asItem() && someoneElses(shown.get(want))) want++;
				if (want >= shown.size() || shown.get(want) != ours[k].asItem()) {
					int found = shown.indexOf(ours[k].asItem());
					failures.add("in " + tab.identifier().getPath() + ", " + name(ours[k]) + " should be " + (k + 1) + " after " + name(before)
						+ (found < 0 ? ", and is not in the tab" : ", and is " + (found - at) + " after it"));
					return;
				}
				want++;
			}
		});
		return this;
	}

	/** Throws with every misplacement found, and for a creative tab registered under the mod's namespace. */
	public void verify() {
		for (var key : BuiltInRegistries.CREATIVE_MODE_TAB.keySet()) {
			if (key.getNamespace().equals(namespace)) failures.add("registers a creative tab of its own, " + key + ", where its items belong beside vanilla's");
		}
		if (!failures.isEmpty()) throw new AssertionError(String.join("\n", failures));
	}

	/** An item another mod added: neither the game's own nor the mod's being checked. */
	private boolean someoneElses(Item item) {
		String owner = BuiltInRegistries.ITEM.getKey(item).getNamespace();
		return !owner.equals("minecraft") && !owner.equals(namespace);
	}

	private static String name(ItemLike item) {
		return BuiltInRegistries.ITEM.getKey(item.asItem()).toString();
	}
}
