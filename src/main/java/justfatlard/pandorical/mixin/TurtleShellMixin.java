package justfatlard.pandorical.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import justfatlard.pandorical.rules.WornAs;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Worn, what counts as a turtle shell gives its breath above water as one does; see {@link WornAs}. */
@Mixin(Player.class)
abstract class TurtleShellMixin {
	@WrapOperation(method = "tick", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/entity/player/Player;isEquipped(Lnet/minecraft/world/item/Item;)Z"))
	private boolean pandorical$countsAsShell(Player player, Item item, Operation<Boolean> original) {
		return original.call(player, item) || WornAs.equipped(player, item);
	}
}
