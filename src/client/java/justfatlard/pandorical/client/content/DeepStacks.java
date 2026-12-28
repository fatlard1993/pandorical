package justfatlard.pandorical.client.content;

import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Stack limits are raised server-side only, and nothing tells the client. A stack already past its
 * item's limit is the evidence: only a server that stacks deeper can have sent it.
 */
public final class DeepStacks {
	private DeepStacks() {}

	public static boolean isDeep(ItemStack stack) {
		return !stack.isEmpty() && stack.getCount() > stack.getMaxStackSize();
	}

	/** Whether a slot the client calls full of this item can take more of it. */
	public static boolean takesMore(Slot slot, ItemStack stack) {
		return isDeep(slot.getItem()) && ItemStack.isSameItemSameComponents(stack, slot.getItem());
	}

	/** How many of this the slot holds, for showing a drag before the server answers it. */
	public static int limit(Slot slot, ItemStack stack) {
		if (!isDeep(stack) && !takesMore(slot, stack)) return Math.min(stack.getMaxStackSize(), slot.getMaxStackSize(stack));
		int room = slot.getMaxStackSize();
		return room < Item.DEFAULT_MAX_STACK_SIZE ? room : Integer.MAX_VALUE;
	}
}
