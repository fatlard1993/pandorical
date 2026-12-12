package justfatlard.pandorical.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import justfatlard.pandorical.rules.WorldRules;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Shift-clicking what may be worn from the inventory puts it on a bare head, when the world asks for
 * that too; otherwise it moves as vanilla's would. Decided on the server, like the slot itself.
 */
@Mixin(InventoryMenu.class)
public abstract class HatShiftClickMixin {
	@ModifyExpressionValue(method = "quickMoveStack", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/entity/player/Player;getEquipmentSlotForItem(Lnet/minecraft/world/item/ItemStack;)Lnet/minecraft/world/entity/EquipmentSlot;"))
	private EquipmentSlot pandorical$toHead(EquipmentSlot slot, Player player, int slotIndex) {
		if (slot != EquipmentSlot.MAINHAND || slotIndex < InventoryMenu.INV_SLOT_START) return slot;
		if (!player.getItemBySlot(EquipmentSlot.HEAD).isEmpty()) return slot;
		MinecraftServer server = player.level().getServer();
		if (server == null || !WorldRules.hatShiftClick(server)) return slot;
		ItemStack moving = ((InventoryMenu) (Object) this).getSlot(slotIndex).getItem();
		return WorldRules.wearable(server, moving) ? EquipmentSlot.HEAD : slot;
	}
}
