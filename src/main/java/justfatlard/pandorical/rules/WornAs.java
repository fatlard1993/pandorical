package justfatlard.pandorical.rules;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.Equippable;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * What something worn counts as besides itself, where the game asks what is worn by what it is
 * rather than by what it carries: a carved pumpkin to an enderman's or a creaking's gaze, a turtle
 * shell for breathing, gold armour to a piglin, and the enchantments an anvil will put on it; and,
 * held, a sword's sweep and the enchantments an enchanting table offers. A mob's
 * head needs none of this: the game reads its {@code mob_visibility} component, which any item can carry.
 */
public final class WornAs {
	private static final List<Function<ItemStack, List<ItemStack>>> ANSWERS = new CopyOnWriteArrayList<>();

	private WornAs() {}

	public static void add(Function<ItemStack, List<ItemStack>> countsAs) {
		ANSWERS.add(countsAs);
	}

	/** Whether anything this counts as passes the test. Not the stack itself: the caller has asked that already. */
	public static boolean any(ItemStack worn, Predicate<ItemStack> test) {
		if (worn.isEmpty()) return false;
		for (Function<ItemStack, List<ItemStack>> answer : ANSWERS) {
			for (ItemStack as : answer.apply(worn)) {
				if (!as.isEmpty() && test.test(as)) return true;
			}
		}
		return false;
	}

	/** Whether this entity wears, in the slot it is made for, something counting as this item: vanilla's own equipped check, counted. */
	public static boolean equipped(LivingEntity entity, Item item) {
		if (ANSWERS.isEmpty()) return false;
		for (EquipmentSlot slot : EquipmentSlot.VALUES) {
			ItemStack stack = entity.getItemBySlot(slot);
			Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
			if (equippable != null && equippable.slot() == slot && any(stack, as -> as.is(item))) return true;
		}
		return false;
	}
}
