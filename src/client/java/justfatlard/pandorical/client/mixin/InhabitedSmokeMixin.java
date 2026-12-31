package justfatlard.pandorical.client.mixin;

import justfatlard.pandorical.client.entitymodel.Inhabited;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A player looking out of a blaze is not blinded by its smoke, which rises from all through it. */
@Mixin(ClientLevel.class)
public abstract class InhabitedSmokeMixin {
	@Inject(method = "tickNonPassenger", at = @At("HEAD"))
	private void pandorical$ticking(Entity entity, CallbackInfo info) {
		Inhabited.ticking(entity);
	}

	@Inject(method = "tickNonPassenger", at = @At("RETURN"))
	private void pandorical$ticked(Entity entity, CallbackInfo info) {
		Inhabited.ticking(null);
	}

	@Inject(method = "doAddParticle", at = @At("HEAD"), cancellable = true)
	private void pandorical$notInTheirEyes(CallbackInfo info) {
		if (Inhabited.inTheirEyes()) info.cancel();
	}
}
