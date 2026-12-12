package justfatlard.pandorical.rules;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Items as an op types them into a setting: an item id, or {@code #} and a tag. A tag is an item tag,
 * or a block tag that the item's block is in, so {@code #minecraft:wool} and
 * {@code #minecraft:mineable/pickaxe} both work.
 */
public final class ItemList {
	private static final Map<List<String>, ItemList> PARSED = Collections.synchronizedMap(new WeakHashMap<>());

	private final boolean empty;
	private final Set<Identifier> items;
	private final List<TagKey<Item>> itemTags;
	private final List<TagKey<Block>> blockTags;

	private ItemList(List<String> source) {
		Set<Identifier> items = new HashSet<>();
		List<TagKey<Item>> itemTags = new ArrayList<>();
		List<TagKey<Block>> blockTags = new ArrayList<>();
		for (String entry : source) {
			Identifier id = idOf(entry);
			if (id == null) continue;
			if (entry.strip().startsWith("#")) {
				itemTags.add(TagKey.create(Registries.ITEM, id));
				blockTags.add(TagKey.create(Registries.BLOCK, id));
			} else {
				items.add(id);
			}
		}
		this.empty = source.isEmpty();
		this.items = items;
		this.itemTags = itemTags;
		this.blockTags = blockTags;
	}

	/** The list parsed, once per distinct list. */
	public static ItemList of(List<String> source) {
		return PARSED.computeIfAbsent(source, ItemList::new);
	}

	public boolean matches(ItemStack stack) {
		if (empty || stack.isEmpty()) return false;
		if (items.contains(BuiltInRegistries.ITEM.getKey(stack.getItem()))) return true;
		for (TagKey<Item> tag : itemTags) {
			if (stack.is(tag)) return true;
		}
		if (stack.getItem() instanceof BlockItem block) {
			for (TagKey<Block> tag : blockTags) {
				if (block.getBlock().defaultBlockState().is(tag)) return true;
			}
		}
		return false;
	}

	/** Why an entry will not do, or null: an item id, or a tag after #. */
	public static @Nullable String problem(List<String> entries) {
		for (String entry : entries) {
			if (idOf(entry) == null) return entry + " is not an item id or a #tag";
		}
		return null;
	}

	private static @Nullable Identifier idOf(String entry) {
		String id = entry.strip();
		return Identifier.tryParse(id.startsWith("#") ? id.substring(1) : id);
	}
}
