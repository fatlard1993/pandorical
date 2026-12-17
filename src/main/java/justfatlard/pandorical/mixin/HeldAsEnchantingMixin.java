package justfatlard.pandorical.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import justfatlard.pandorical.rules.WornAs;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * An enchanting table offers what counts as something that thing's enchantments, as an anvil puts
 * them on it ({@link HatAnvilMixin}): the table asks an enchantment's primary items, by tag; see {@link WornAs}.
 */
@Mixin(Enchantment.class)
public abstract class HeldAsEnchantingMixin {
	@ModifyReturnValue(method = "isPrimaryItem", at = @At("RETURN"))
	private boolean pandorical$primaryAs(boolean primary, ItemStack stack) {
		return primary || WornAs.any(stack, as -> ((Enchantment) (Object) this).isPrimaryItem(as));
	}
}
