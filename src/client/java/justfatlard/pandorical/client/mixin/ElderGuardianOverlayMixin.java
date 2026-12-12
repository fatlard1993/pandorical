package justfatlard.pandorical.client.mixin;

import justfatlard.pandorical.client.render.ScreenOverlays;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

/**
 * The elder guardian's face over the view, as faint and as large as {@link ScreenOverlays} says.
 *
 * <p>The face is scaled and then pushed out in front of the eye, so the push is scaled with it,
 * and a face shrunk about the eye alone looks the same size from it. The push is undone by as
 * much as the face is shrunk, leaving it as far away and smaller.
 */
@Mixin(targets = "net.minecraft.client.particle.ElderGuardianParticleGroup$ElderGuardianParticleRenderState")
public abstract class ElderGuardianOverlayMixin {
	@ModifyArg(method = "fromParticle", index = 0, at = @At(value = "INVOKE", target = "Lnet/minecraft/util/ARGB;colorFromFloat(FFFF)I"))
	private static float pandorical$opacity(float alpha) {
		return alpha * ScreenOverlays.elderGuardianOpacity();
	}

	@ModifyArgs(method = "fromParticle", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;scale(FFF)V"))
	private static void pandorical$smaller(Args args) {
		float scale = ScreenOverlays.elderGuardianScale();
		for (int i = 0; i < 3; i++) args.set(i, args.<Float>get(i) * scale);
	}

	@ModifyArgs(method = "fromParticle", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;translate(FFF)V"))
	private static void pandorical$asFar(Args args) {
		float scale = ScreenOverlays.elderGuardianScale();
		for (int i = 0; i < 3; i++) args.set(i, args.<Float>get(i) / scale);
	}
}
