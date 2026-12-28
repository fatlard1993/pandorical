package justfatlard.pandorical.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import justfatlard.pandorical.client.content.DeepStacks;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The screen leaves a slot out of a drag, or of a shift double click, once it holds more than the
 * item's own limit, so the server is never asked. The two that draw a drag as it goes cap each slot
 * at the same limit.
 */
@Mixin(AbstractContainerScreen.class)
public abstract class DeepStackDragMixin {

	@WrapOperation(
		method = {"shouldAddSlotToQuickCraft", "updateQuickCrafting", "handleDoublePress"},
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/inventory/AbstractContainerMenu;canItemQuickReplace(Lnet/minecraft/world/inventory/Slot;Lnet/minecraft/world/item/ItemStack;Z)Z")
	)
	private boolean pandorical$deepSlotTakesMore(Slot slot, ItemStack stack, boolean ignoreSize, Operation<Boolean> original) {
		return original.call(slot, stack, ignoreSize) || slot != null && DeepStacks.takesMore(slot, stack);
	}

	@WrapOperation(
		method = {"updateQuickCrafting", "recalculateQuickCraftRemaining"},
		at = @At(value = "INVOKE", target = "Ljava/lang/Math;min(II)I", ordinal = 0)
	)
	private int pandorical$deepSlotLimit(int ofItem, int ofSlot, Operation<Integer> original) {
		return ofSlot;
	}

	@WrapOperation(
		method = {"updateQuickCrafting", "recalculateQuickCraftRemaining"},
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/inventory/Slot;getMaxStackSize(Lnet/minecraft/world/item/ItemStack;)I")
	)
	private int pandorical$deepLimit(Slot slot, ItemStack stack, Operation<Integer> original) {
		return DeepStacks.limit(slot, stack);
	}
}
