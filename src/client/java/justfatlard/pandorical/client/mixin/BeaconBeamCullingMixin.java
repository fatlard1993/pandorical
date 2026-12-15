package justfatlard.pandorical.client.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import justfatlard.pandorical.client.render.Culling;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BeaconRenderer;
import net.minecraft.client.renderer.blockentity.state.BeaconRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A beacon is drawn wherever it is, its beam reaching the sky; each section of beam out of view is left out. */
@Mixin(BeaconRenderer.class)
public abstract class BeaconBeamCullingMixin {
	@WrapWithCondition(method = "submit", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/renderer/blockentity/BeaconRenderer;submitBeaconBeam(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;FFIII)V"))
	private boolean pandorical$beamInView(PoseStack poseStack, SubmitNodeCollector collector, float radiusScale, float time,
			int start, int height, int color,
			@Local(argsOnly = true) BeaconRenderState state, @Local(argsOnly = true) CameraRenderState camera) {
		return Culling.beamInView(state.blockPos, start, height, 0.25F * radiusScale, camera.cullFrustum);
	}
}
