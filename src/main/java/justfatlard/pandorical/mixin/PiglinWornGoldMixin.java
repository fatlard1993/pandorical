package justfatlard.pandorical.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import justfatlard.pandorical.rules.WornAs;
import justfatlard.pandorical.rules.WornGold;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.monster.piglin.PiglinAi;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A piglin takes a block of gold, an ingot or anything else of gold worn on the head for gold armour;
 * see {@link WornGold}. So too what counts, worn, as gold armour; see {@link WornAs}.
 */
@Mixin(PiglinAi.class)
abstract class PiglinWornGoldMixin {
	@WrapOperation(method = "isWearingSafeArmor", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/item/ItemStack;is(Lnet/minecraft/tags/TagKey;)Z"))
	private static boolean pandorical$wornGold(ItemStack worn, TagKey<Item> safe, Operation<Boolean> original) {
		return original.call(worn, safe) || WornGold.is(worn) || WornAs.any(worn, as -> original.call(as, safe));
	}
}
