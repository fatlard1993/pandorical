package justfatlard.pandorical.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.gui.screens.inventory.AnvilScreen;
import net.minecraft.client.gui.screens.inventory.ItemCombinerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AnvilMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * An anvil's price at 40 levels and up, where vanilla writes Too Expensive! whatever the server
 * decided. A server that refuses the work sends no result, so a result there means it is for sale.
 */
@Mixin(AnvilScreen.class)
public abstract class AnvilPriceMixin extends ItemCombinerScreen<AnvilMenu> {
	private AnvilPriceMixin(AnvilMenu menu, Inventory inventory, Component title, Identifier background) {
		super(menu, inventory, title, background);
	}

	@ModifyExpressionValue(method = "extractLabels", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/player/LocalPlayer;hasInfiniteMaterials()Z"))
	private boolean pandorical$forSale(boolean infiniteMaterials) {
		return infiniteMaterials || menu.getSlot(menu.getResultSlot()).hasItem();
	}
}
