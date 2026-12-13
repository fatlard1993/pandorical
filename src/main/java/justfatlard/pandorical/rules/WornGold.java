package justfatlard.pandorical.rules;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;

/**
 * What a piglin takes for gold when it is worn: gold armour, as in vanilla, and anything in
 * {@code #pandorical:worn_as_gold}, which holds everything piglins love (an ingot, a block of gold,
 * a golden apple), or that a mod's test says is gold, for an item whose gold is in its contents.
 */
public final class WornGold {
	public static final TagKey<Item> TAG = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("pandorical", "worn_as_gold"));
	private static final List<Predicate<ItemStack>> TESTS = new CopyOnWriteArrayList<>();

	private WornGold() {}

	public static void add(Predicate<ItemStack> test) {
		TESTS.add(test);
	}

	public static boolean is(ItemStack stack) {
		if (stack.isEmpty()) return false;
		if (stack.is(TAG)) return true;
		for (Predicate<ItemStack> test : TESTS) {
			if (test.test(stack)) return true;
		}
		return false;
	}
}
