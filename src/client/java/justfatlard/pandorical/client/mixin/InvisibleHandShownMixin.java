package justfatlard.pandorical.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import justfatlard.pandorical.client.render.ScreenOverlays;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Your own hand drawn while you are invisible, when {@link ScreenOverlays} says to show some of it. */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
public abstract class InvisibleHandShownMixin {
	@ModifyExpressionValue(method = "*", at = @At(value = "FIELD",
		target = "Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;isInvisible:Z"))
	private boolean pandorical$handWhileInvisible(boolean invisible) {
		return invisible && ScreenOverlays.handWhileInvisible() == 0F;
	}
}
