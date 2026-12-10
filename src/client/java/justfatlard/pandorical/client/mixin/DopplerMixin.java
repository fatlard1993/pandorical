package justfatlard.pandorical.client.mixin;

import com.mojang.blaze3d.audio.Channel;
import justfatlard.pandorical.client.ambience.Doppler;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A moving sound's speed, from where it was a tick ago, so it bends as it passes. */
@Mixin(Channel.class)
public abstract class DopplerMixin {
	@Unique
	private @Nullable Vec3 pandorical$was;

	@Inject(method = "setSelfPosition", at = @At("TAIL"))
	private void pandorical$moving(Vec3 position, CallbackInfo ci) {
		Doppler.moved((Channel) (Object) this, pandorical$was, position);
		pandorical$was = position;
	}
}
