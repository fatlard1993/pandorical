package justfatlard.pandorical.client.mixin;

import justfatlard.pandorical.client.body.Ragdolls;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The dying are drawn as the body that fell from them, and a figure only once that body has come to rest. */
@Mixin(EntityRenderDispatcher.class)
public abstract class BodyHidesEntityMixin {
	@Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
	private void pandorical$fallen(Entity entity, Frustum culler, double camX, double camY, double camZ, float partialTicks,
			CallbackInfoReturnable<Boolean> cir) {
		if (Ragdolls.hidden(entity)) cir.setReturnValue(false);
	}
}
