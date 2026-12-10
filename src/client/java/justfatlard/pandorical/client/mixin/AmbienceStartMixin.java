package justfatlard.pandorical.client.mixin;

import com.mojang.blaze3d.audio.Channel;
import justfatlard.pandorical.client.ambience.Acoustics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A sound shaped to start partway in is moved there as it starts, once its buffer is on the source. */
@Mixin(Channel.class)
public abstract class AmbienceStartMixin {
	@Inject(method = "play", at = @At("HEAD"))
	private void pandorical$startPartway(CallbackInfo ci) {
		Acoustics.starting((Channel) (Object) this);
	}
}
