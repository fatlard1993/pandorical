package justfatlard.pandorical.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import justfatlard.pandorical.rules.WorldRules;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ArmorSlot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A player's helmet slot taking anything while the world allows it. Decided on the server: a client
 * that does not know the rule guesses the slot refuses, and the server's answer puts it right.
 */
@Mixin(ArmorSlot.class)
public abstract class WearAnythingMixin {
	@Shadow @Final private LivingEntity owner;
	@Shadow @Final private EquipmentSlot slot;

	@ModifyReturnValue(method = "mayPlace", at = @At("RETURN"))
	private boolean pandorical$wearAnything(boolean fits, ItemStack stack) {
		if (fits || slot != EquipmentSlot.HEAD || !(owner instanceof Player)) return fits;
		return WorldRules.wearable(owner.level().getServer(), stack);
	}
}
