package justfatlard.pandorical.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import justfatlard.pandorical.client.ambience.Ambience;
import net.minecraft.client.Minecraft;
import net.minecraft.client.sounds.MusicManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Music fades back for a storm, the deep dark, a raid or a weeping portal, by vanilla's own fade, and returns after. */
@Mixin(MusicManager.class)
public abstract class AmbienceMusicMixin {
	@WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;getMusicVolume()F"))
	private float pandorical$stepAside(Minecraft client, Operation<Float> original) {
		return original.call(client) * Ambience.musicShare();
	}
}
