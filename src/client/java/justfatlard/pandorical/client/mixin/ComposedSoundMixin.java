package justfatlard.pandorical.client.mixin;

import justfatlard.pandorical.client.ambience.AmbienceSound;
import justfatlard.pandorical.client.ambience.Sounding;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A sound the game is asked for that a resource pack composed is played as composed; a loud one may echo. */
@Mixin(SoundEngine.class)
public abstract class ComposedSoundMixin {
	@Inject(method = "play", at = @At("HEAD"), cancellable = true)
	private void pandorical$composed(SoundInstance instance, CallbackInfoReturnable<SoundEngine.PlayResult> cir) {
		if (instance instanceof AmbienceSound) return;
		if (Sounding.composed(instance)) cir.setReturnValue(SoundEngine.PlayResult.STARTED);
	}
}
