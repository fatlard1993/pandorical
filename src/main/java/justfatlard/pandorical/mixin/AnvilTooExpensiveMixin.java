package justfatlard.pandorical.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import justfatlard.pandorical.rules.WorldRules;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.ItemCombinerMenu;
import net.minecraft.world.inventory.ItemCombinerMenuSlotDefinition;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Slice;

/**
 * Work of 40 levels or more goes through while {@link WorldRules#tooExpensive} is off. A stack in the
 * first slot is still refused: vanilla prices enchanting one at 40 to rule it out, and letting it
 * through would enchant the whole stack for one book.
 */
@Mixin(AnvilMenu.class)
public abstract class AnvilTooExpensiveMixin extends ItemCombinerMenu {
	private AnvilTooExpensiveMixin(MenuType<?> type, int id, Inventory inventory, ContainerLevelAccess access,
			ItemCombinerMenuSlotDefinition slots) {
		super(type, id, inventory, access, slots);
	}

	/** The slice starts at the 39 a lone rename is held to, leaving one check after it: the refusal's. */
	@ModifyExpressionValue(method = "createResult",
		slice = @Slice(from = @At(value = "CONSTANT", args = "intValue=39")),
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;hasInfiniteMaterials()Z"))
	private boolean pandorical$paysAnyPrice(boolean infiniteMaterials) {
		if (infiniteMaterials) return true;
		MinecraftServer server = player.level().getServer();
		if (server == null || WorldRules.tooExpensive(server) || inputSlots.getItem(0).getCount() != 1) return false;
		// The client works the same job out for itself, refuses it and empties its result slot. Recorded
		// here, or a result no different from the last is never sent again and the slot stays empty.
		setRemoteSlot(getResultSlot(), ItemStack.EMPTY);
		return true;
	}
}
