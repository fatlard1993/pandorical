package justfatlard.pandorical.client.mixin;

import justfatlard.pandorical.client.ambience.AmbienceSound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The ambience's sounds keep their own pitch past vanilla's half-to-double: a chime three times up is a bird. */
@Mixin(SoundEngine.class)
public abstract class AmbiencePitchMixin {
	@Inject(method = "calculatePitch", at = @At("HEAD"), cancellable = true)
	private void pandorical$ownPitch(SoundInstance instance, CallbackInfoReturnable<Float> cir) {
		if (instance instanceof AmbienceSound) cir.setReturnValue(Math.clamp(instance.getPitch(), 0.1F, 6.0F));
	}
}
