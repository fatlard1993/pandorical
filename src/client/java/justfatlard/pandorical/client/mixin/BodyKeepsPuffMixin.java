package justfatlard.pandorical.client.mixin;

import justfatlard.pandorical.client.body.Ragdolls;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The puff of smoke a death ends in comes from where the body lies as it fades, not where the entity stood. */
@Mixin(LivingEntity.class)
public abstract class BodyKeepsPuffMixin {
	@Inject(method = "handleEntityEvent", at = @At("HEAD"), cancellable = true)
	private void pandorical$notYet(byte id, CallbackInfo ci) {
		LivingEntity self = (LivingEntity) (Object) this;
		if (id == EntityEvent.POOF && self.level().isClientSide() && Ragdolls.fell(self)) ci.cancel();
	}
}
