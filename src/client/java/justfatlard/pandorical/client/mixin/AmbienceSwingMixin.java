package justfatlard.pandorical.client.mixin;

import justfatlard.pandorical.client.ambience.Ambience;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The attack key pressed, so a swing strand can whoosh. */
@Mixin(Minecraft.class)
public abstract class AmbienceSwingMixin {
	@Inject(method = "startAttack", at = @At("HEAD"))
	private void pandorical$swung(CallbackInfoReturnable<Boolean> cir) {
		Ambience.swung();
	}
}
