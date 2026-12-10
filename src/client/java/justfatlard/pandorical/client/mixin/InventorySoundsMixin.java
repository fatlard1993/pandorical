package justfatlard.pandorical.client.mixin;

import justfatlard.pandorical.client.ambience.InventorySounds;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.ContainerInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A slot clicked in any container screen, for the inventory sounds. */
@Mixin(AbstractContainerScreen.class)
public abstract class InventorySoundsMixin {
	@Inject(method = "slotClicked", at = @At("HEAD"))
	private void pandorical$clicked(SlotWidget widget, int slot, int button, ContainerInput input, CallbackInfo ci) {
		InventorySounds.clicked(widget == null ? null : widget.slot().getItem());
	}
}
