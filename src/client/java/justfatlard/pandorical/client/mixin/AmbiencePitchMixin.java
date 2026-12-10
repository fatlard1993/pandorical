package justfatlard.pandorical.client.mixin;

import justfatlard.pandorical.client.ambience.Acoustics;
import justfatlard.pandorical.client.ambience.AmbienceSound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The ambience's sounds keep their own pitch past vanilla's half-to-double: a chime three times up
 * is a bird. And in a dream every sound in the world is a little lower, set here so a ticking
 * sound, which has its pitch set again every tick, stays lower too.
 */
@Mixin(SoundEngine.class)
public abstract class AmbiencePitchMixin {
	@Inject(method = "calculatePitch", at = @At("RETURN"), cancellable = true)
	private void pandorical$ownPitch(SoundInstance instance, CallbackInfoReturnable<Float> cir) {
		float pitch = instance instanceof AmbienceSound ? Math.clamp(instance.getPitch(), 0.1F, 6.0F) : cir.getReturnValueF();
		cir.setReturnValue(pitch * Acoustics.pitchShare(instance));
	}
}
