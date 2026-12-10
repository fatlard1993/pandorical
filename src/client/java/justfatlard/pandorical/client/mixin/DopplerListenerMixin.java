package justfatlard.pandorical.client.mixin;

import com.mojang.blaze3d.audio.Listener;
import com.mojang.blaze3d.audio.ListenerTransform;
import justfatlard.pandorical.client.ambience.Doppler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The listener's speed, from where the camera was a frame ago. */
@Mixin(Listener.class)
public abstract class DopplerListenerMixin {
	@Inject(method = "setTransform", at = @At("TAIL"))
	private void pandorical$moving(ListenerTransform transform, CallbackInfo ci) {
		Doppler.listener(transform.position());
	}
}
