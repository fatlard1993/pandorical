package justfatlard.pandorical.client.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import justfatlard.pandorical.client.maprelief.ClientMapReliefs;
import justfatlard.pandorical.client.render.Culling;
import net.minecraft.client.renderer.MapRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.ItemFrameRenderer;
import net.minecraft.client.renderer.entity.state.ItemFrameRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.MapRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A map seen from behind its frame is hidden by the frame's board, so it is not built, unless the
 * frame is invisible or the map stands up as a relief. An item stands out of its frame and can be
 * seen from the side, so only distance leaves one out.
 */
@Mixin(ItemFrameRenderer.class)
public abstract class FramedCullingMixin {
	private static final String SUBMIT = "submit(Lnet/minecraft/client/renderer/entity/state/ItemFrameRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V";

	@WrapWithCondition(method = SUBMIT, at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/renderer/MapRenderer;submit(Lnet/minecraft/client/renderer/state/MapRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ZI)V"))
	private boolean pandorical$mapFacesCamera(MapRenderer renderer, MapRenderState map, PoseStack poseStack,
			SubmitNodeCollector collector, boolean showOnlyFrame, int light,
			@Local(argsOnly = true) ItemFrameRenderState state, @Local(argsOnly = true) CameraRenderState camera) {
		if (state.isInvisible || ((ClientMapReliefs.Holder) state).pandorical$relief() != null) return true;
		return Culling.mapFacesCamera(new Vec3(state.x, state.y, state.z), state.direction, camera.pos);
	}

	@WrapWithCondition(method = SUBMIT, at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V"))
	private boolean pandorical$itemNear(ItemStackRenderState item, PoseStack poseStack, SubmitNodeCollector collector,
			int light, int overlay, int outline,
			@Local(argsOnly = true) ItemFrameRenderState state, @Local(argsOnly = true) CameraRenderState camera) {
		return Culling.frameItemNear(new Vec3(state.x, state.y, state.z), camera.pos);
	}
}
