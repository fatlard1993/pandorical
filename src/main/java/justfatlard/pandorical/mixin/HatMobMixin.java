package justfatlard.pandorical.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import justfatlard.pandorical.rules.WorldRules;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A mob that picks up what may be worn puts it on a bare head instead of in its hand, when the world asks. */
@Mixin(Mob.class)
public abstract class HatMobMixin {
	@ModifyExpressionValue(method = "equipItemIfPossible", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/entity/Mob;getEquipmentSlotForItem(Lnet/minecraft/world/item/ItemStack;)Lnet/minecraft/world/entity/EquipmentSlot;"))
	private EquipmentSlot pandorical$toHead(EquipmentSlot slot, ServerLevel level, ItemStack stack) {
		Mob mob = (Mob) (Object) this;
		if (slot != EquipmentSlot.MAINHAND || !mob.canUseSlot(EquipmentSlot.HEAD)) return slot;
		if (!mob.getItemBySlot(EquipmentSlot.HEAD).isEmpty()) return slot;
		return wears(level, stack) ? EquipmentSlot.HEAD : slot;
	}

	@WrapOperation(method = "equipItemIfPossible", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/entity/Mob;isEquippableInSlot(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/EquipmentSlot;)Z"))
	private boolean pandorical$headTakesIt(Mob mob, ItemStack stack, EquipmentSlot slot, Operation<Boolean> original, ServerLevel level) {
		return original.call(mob, stack, slot) || slot == EquipmentSlot.HEAD && wears(level, stack);
	}

	private static boolean wears(ServerLevel level, ItemStack stack) {
		return WorldRules.hatMobs(level.getServer()) && WorldRules.wearable(level.getServer(), stack);
	}
}
