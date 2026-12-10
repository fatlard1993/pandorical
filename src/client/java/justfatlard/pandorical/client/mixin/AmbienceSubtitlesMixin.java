package justfatlard.pandorical.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import justfatlard.pandorical.client.ambience.AmbienceSound;
import net.minecraft.client.gui.components.SubtitleOverlay;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The ambience's sounds subtitled as their strands say, or not at all; never as the sound they borrow. */
@Mixin(SubtitleOverlay.class)
public abstract class AmbienceSubtitlesMixin {
	@WrapOperation(method = "onPlaySound", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/sounds/WeighedSoundEvents;getSubtitle()Lnet/minecraft/network/chat/Component;"))
	private Component pandorical$ownSubtitle(WeighedSoundEvents events, Operation<Component> original, SoundInstance sound) {
		return sound instanceof AmbienceSound ambience ? ambience.subtitle() : original.call(events);
	}
}
