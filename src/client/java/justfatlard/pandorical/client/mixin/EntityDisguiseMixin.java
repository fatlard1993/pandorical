package justfatlard.pandorical.client.mixin;

import justfatlard.pandorical.client.entitymodel.ClientDisguises;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A disguised entity's render state is its stand-in's: the state names the stand-in's type, so the
 * stand-in's renderer is the one that draws it.
 */
@Mixin(EntityRenderDispatcher.class)
public abstract class EntityDisguiseMixin {
	@Inject(method = "extractEntity", at = @At("HEAD"), cancellable = true)
	private void pandorical$disguise(Entity entity, float partialTicks, CallbackInfoReturnable<EntityRenderState> cir) {
		LivingEntity body = ClientDisguises.body(entity);
		if (body != null) cir.setReturnValue(((EntityRenderDispatcher) (Object) this).getRenderer(body).createRenderState(body, partialTicks));
	}
}
