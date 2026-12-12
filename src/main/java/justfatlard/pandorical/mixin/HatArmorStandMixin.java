package justfatlard.pandorical.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import justfatlard.pandorical.rules.Hats;
import justfatlard.pandorical.rules.WorldRules;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** What may be worn, used on an armour stand's head, goes on its head rather than in its hand. */
@Mixin(ArmorStand.class)
public abstract class HatArmorStandMixin {
	@ModifyExpressionValue(method = "interact", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/entity/decoration/ArmorStand;getEquipmentSlotForItem(Lnet/minecraft/world/item/ItemStack;)Lnet/minecraft/world/entity/EquipmentSlot;"))
	private EquipmentSlot pandorical$onHead(EquipmentSlot slot, Player player, InteractionHand hand, Vec3 location) {
		ArmorStand stand = (ArmorStand) (Object) this;
		if (slot != EquipmentSlot.MAINHAND || !Hats.onHead(stand, location)) return slot;
		return WorldRules.wearable(stand.level().getServer(), player.getItemInHand(hand)) ? EquipmentSlot.HEAD : slot;
	}
}
