package justfatlard.pandorical.work;

import java.util.function.Predicate;

import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;

/**
 * Moving whole stacks in and out of a container, by the container's own rules.
 *
 * <p>Every limit is asked of both the stack and the container, never assumed to be sixty-four. With
 * stackz installed a chest holds millions of one item and a furnace still sixty-four, and asking
 * both is what makes either right without this mod knowing stackz is there.
 */
public final class Containers {
	private Containers() {}

	/** The most of this stack one slot of this container holds. */
	public static int limit(Container container, ItemStack stack) {
		return Math.min(stack.getMaxStackSize(), container.getMaxStackSize(stack));
	}

	/** Whether this container holds an item of this kind anywhere. */
	public static boolean holds(Container container, ItemStack like) {
		for (int slot = 0; slot < container.getContainerSize(); slot++) {
			if (ItemStack.isSameItem(container.getItem(slot), like)) return true;
		}
		return false;
	}

	/** The first slot holding a stack {@code wanted} accepts, or -1. */
	public static int firstSlot(Container container, Predicate<ItemStack> wanted) {
		for (int slot = 0; slot < container.getContainerSize(); slot++) {
			ItemStack stack = container.getItem(slot);
			if (!stack.isEmpty() && wanted.test(stack)) return slot;
		}
		return -1;
	}

	/** Takes the whole stack from {@code slot}. */
	public static ItemStack takeWhole(Container container, int slot) {
		ItemStack taken = container.removeItem(slot, container.getItem(slot).getCount());
		container.setChanged();
		return taken;
	}

	/**
	 * Puts as much of {@code stack} in as fits and returns what is left. Stacks of it already there
	 * are topped up before an empty slot is started, so a chest of cobblestone stays a chest of full
	 * stacks rather than filling its gaps with part ones.
	 */
	public static ItemStack insert(Container container, ItemStack stack) {
		ItemStack left = stack.copy();
		for (int slot = 0; slot < container.getContainerSize() && !left.isEmpty(); slot++) {
			ItemStack there = container.getItem(slot);
			if (there.isEmpty() || !ItemStack.isSameItemSameComponents(there, left)) continue;
			if (!container.canPlaceItem(slot, left)) continue;
			int room = limit(container, there) - there.getCount();
			if (room <= 0) continue;
			int moved = Math.min(room, left.getCount());
			there.grow(moved);
			left.shrink(moved);
			container.setItem(slot, there);
		}
		for (int slot = 0; slot < container.getContainerSize() && !left.isEmpty(); slot++) {
			if (!container.getItem(slot).isEmpty() || !container.canPlaceItem(slot, left)) continue;
			int moved = Math.min(limit(container, left), left.getCount());
			container.setItem(slot, left.split(moved));
		}
		container.setChanged();
		return left;
	}
}
