package justfatlard.pandorical.client.mixin;

import justfatlard.pandorical.client.body.Ragdolls;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The game's shadow is a disc under the feet of somebody standing: beside a figure lying down it is a dark pool. */
@Mixin(EntityRenderer.class)
public abstract class BodyCastsNoDiscMixin {
	@Inject(method = "finalizeRenderState", at = @At("TAIL"))
	private void pandorical$noDisc(Entity entity, EntityRenderState state, CallbackInfo ci) {
		if (Ragdolls.lies(entity)) state.shadowPieces.clear();
	}
}
