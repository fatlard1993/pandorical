package justfatlard.pandorical.client.mixin;

import justfatlard.pandorical.client.entitymodel.Inhabited;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Of a player and the entity they are being, one is drawn. Left out here and not where a render state
 * is made: the game makes the player's own every frame, drawn or not, and stops without it.
 */
@Mixin(EntityRenderDispatcher.class)
public abstract class InhabitedMixin {
	@Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
	private void pandorical$oneOfTheTwo(Entity entity, Frustum culler, double camX, double camY, double camZ, float partialTicks,
			CallbackInfoReturnable<Boolean> cir) {
		if (Inhabited.hidden(entity)) cir.setReturnValue(false);
	}
}
