package justfatlard.pandorical.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import justfatlard.pandorical.client.ambience.ScreenHush;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.sounds.SoundSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A hushing screen's silence, at the three places a sound's volume is set: as it starts, each
 * tick for a ticking sound, and when the volumes are refreshed, which is how the hush comes and
 * goes for the rest. A sound starting under the hush is started silent rather than skipped, so a
 * loop begun while the screen was open is there when it closes.
 */
@Mixin(SoundEngine.class)
public abstract class ScreenHushMixin {
	@ModifyReturnValue(method = "calculateVolume(Lnet/minecraft/client/resources/sounds/SoundInstance;)F", at = @At("RETURN"))
	private float pandorical$hushed(float volume, SoundInstance instance) {
		return volume * ScreenHush.share(instance);
	}

	@WrapOperation(method = "play", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/sounds/SoundEngine;calculateVolume(FLnet/minecraft/sounds/SoundSource;)F"))
	private float pandorical$hushedAtStart(SoundEngine engine, float volume, SoundSource source, Operation<Float> original,
	                                       SoundInstance instance) {
		return original.call(engine, volume, source) * ScreenHush.share(instance);
	}

	@WrapOperation(method = "play", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/resources/sounds/SoundInstance;canStartSilent()Z"))
	private boolean pandorical$startsUnderTheHush(SoundInstance instance, Operation<Boolean> original) {
		return original.call(instance) || ScreenHush.hushes(instance);
	}
}
