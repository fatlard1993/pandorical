package justfatlard.pandorical.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import justfatlard.pandorical.rules.Hats;
import justfatlard.pandorical.rules.WorldRules;
import justfatlard.pandorical.rules.WornAs;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.ItemCombinerMenu;
import net.minecraft.world.inventory.ItemCombinerMenuSlotDefinition;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * On an anvil, what may be worn takes a helmet's enchantments from a book: a curse of binding, aqua
 * affinity. What counts, worn, as something else takes that thing's; see {@link WornAs}.
 */
@Mixin(AnvilMenu.class)
public abstract class HatAnvilMixin extends ItemCombinerMenu {
	private HatAnvilMixin(MenuType<?> type, int id, Inventory inventory, ContainerLevelAccess access,
			ItemCombinerMenuSlotDefinition slots) {
		super(type, id, inventory, access, slots);
	}

	@WrapOperation(method = "createResult", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/item/enchantment/Enchantment;canEnchant(Lnet/minecraft/world/item/ItemStack;)Z"))
	private boolean pandorical$hatTakesIt(Enchantment enchantment, ItemStack input, Operation<Boolean> original) {
		if (original.call(enchantment, input)) return true;
		if (WornAs.any(input, as -> original.call(enchantment, as))) return true;
		if (player.isEquippableInSlot(input, EquipmentSlot.HEAD)) return false;
		return Hats.helmetTakes(enchantment) && WorldRules.wearable(player.level().getServer(), input);
	}
}
