package justfatlard.pandorical.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import justfatlard.pandorical.client.render.ScreenOverlays;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Your hand drawn with the HUD hidden, when {@link ScreenOverlays} says to keep it. */
@Mixin(GameRenderer.class)
public abstract class HandWithHudHiddenMixin {
	@ModifyExpressionValue(method = "renderItemInHand", at = @At(value = "FIELD",
		target = "Lnet/minecraft/client/renderer/state/gui/GuiRenderState;isHudHidden:Z"))
	private boolean pandorical$keepHand(boolean hidden) {
		return hidden && !ScreenOverlays.handWithHudHidden();
	}
}
