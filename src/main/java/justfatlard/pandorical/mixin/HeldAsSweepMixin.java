package justfatlard.pandorical.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import justfatlard.pandorical.rules.WornAs;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** What counts as a sword sweeps as one: vanilla asks the sword tag of what is in hand; see {@link WornAs}. */
@Mixin(Player.class)
public abstract class HeldAsSweepMixin {
	@WrapOperation(method = "isSweepAttack", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/item/ItemStack;is(Lnet/minecraft/tags/TagKey;)Z"))
	private boolean pandorical$sweepsAs(ItemStack held, TagKey<Item> tag, Operation<Boolean> original) {
		return original.call(held, tag) || WornAs.any(held, as -> original.call(as, tag));
	}
}
