package justfatlard.pandorical.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import justfatlard.pandorical.rules.WornAs;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Worn on the head, what counts as a carved pumpkin hides the wearer's gaze as one does; see
 * {@link WornAs}. The check is the static predicate endermen and the creaking both ask.
 */
@Mixin(LivingEntity.class)
abstract class GazeDisguiseMixin {
	@WrapOperation(method = "lambda$static$0", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/item/ItemStack;is(Lnet/minecraft/tags/TagKey;)Z"))
	private static boolean pandorical$countsAsDisguise(ItemStack helmet, TagKey<Item> disguise, Operation<Boolean> original) {
		return original.call(helmet, disguise) || WornAs.any(helmet, as -> original.call(as, disguise));
	}
}
