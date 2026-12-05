package justfatlard.pandorical.mixin;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.ValueInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A pile Drop Stacker saved is put back into ordinary stacks, since Pandorical, which takes its
 * place, keeps no piles past a stack: nothing in it is lost, and nothing goes on as an oversized
 * stack that a hopper or a player would take whole.
 *
 * <p>Drop Stacker saved a pile of up to 99 as one oversized stack, and a bigger one as 99 with
 * the true count under {@code DropStackerCount}; its count label went into the item's custom name,
 * flagged {@code DropStackerLabel}, and is cleared rather than left naming the item. The stack
 * keeps one stack's worth; the rest drops as more stacks where it lies, on its first tick.
 */
@Mixin(ItemEntity.class)
public abstract class ItemEntityDropStackerMixin {
	@Unique private int pandorical$owed;

	@Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
	private void pandorical$splitPile(ValueInput input, CallbackInfo ci) {
		ItemEntity self = (ItemEntity) (Object) this;
		if (input.getBooleanOr("DropStackerLabel", false) && self.getCustomName() != null) {
			self.setCustomName(null);
			self.setCustomNameVisible(false);
		}
		ItemStack stack = self.getItem();
		if (stack.isEmpty()) return;
		int total = stack.getCount();
		int saved = input.getIntOr("DropStackerCount", 0);
		if (total == net.minecraft.world.item.Item.ABSOLUTE_MAX_STACK_SIZE && saved > total) total = saved;
		int most = stack.getMaxStackSize();
		if (total <= most) return;
		self.setItem(stack.copyWithCount(most));
		pandorical$owed = total - most;
	}

	@Inject(method = "tick", at = @At("HEAD"))
	private void pandorical$dropOwed(CallbackInfo ci) {
		if (pandorical$owed <= 0) return;
		ItemEntity self = (ItemEntity) (Object) this;
		if (!(self.level() instanceof ServerLevel level)) return;
		ItemStack stack = self.getItem();
		int most = Math.max(1, stack.getMaxStackSize());
		while (pandorical$owed > 0) {
			int count = Math.min(most, pandorical$owed);
			pandorical$owed -= count;
			ItemEntity more = new ItemEntity(level, self.getX(), self.getY(), self.getZ(), stack.copyWithCount(count), 0, 0, 0);
			more.setDefaultPickUpDelay();
			level.addFreshEntity(more);
		}
	}
}
