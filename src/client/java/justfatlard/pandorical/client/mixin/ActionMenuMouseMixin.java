package justfatlard.pandorical.client.mixin;

import justfatlard.pandorical.client.actions.ActionMenus;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** An action menu opens on its mouse button's press, after the game has had it, as on a key's. */
@Mixin(MouseHandler.class)
public abstract class ActionMenuMouseMixin {

	@Inject(method = "onButton", at = @At("TAIL"))
	private void pandorical$openActionMenu(long window, MouseButtonInfo info, int action, CallbackInfo ci) {
		ActionMenus.mousePressed(action, info.button());
	}
}
