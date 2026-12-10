package justfatlard.pandorical.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.audio.Channel;
import java.util.function.Consumer;
import justfatlard.pandorical.client.ambience.Acoustics;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.ChannelAccess;
import net.minecraft.client.sounds.SoundEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Each sound's channel setup also gives it its share of the room and its muffling. */
@Mixin(SoundEngine.class)
public abstract class AcousticsMixin {
	@WrapOperation(method = "play", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/sounds/ChannelAccess$ChannelHandle;execute(Ljava/util/function/Consumer;)V"))
	private void pandorical$inTheRoom(ChannelAccess.ChannelHandle handle, Consumer<Channel> setup, Operation<Void> original, SoundInstance instance) {
		float clarity = Acoustics.clarity(instance);
		var tone = instance instanceof justfatlard.pandorical.client.ambience.AmbienceSound ambience ? ambience.tone() : null;
		original.call(handle, setup.andThen(channel -> Acoustics.apply(channel, clarity, tone)));
	}
}
