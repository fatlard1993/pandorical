package justfatlard.pandorical.client.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.mojang.blaze3d.vertex.PoseStack;
import justfatlard.pandorical.client.render.Culling;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.AbstractSignRenderer;
import net.minecraft.client.renderer.blockentity.state.SignRenderState;
import net.minecraft.world.level.block.entity.SignText;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A side of a sign's text seen from behind is hidden by the board, so it is not built. */
@Mixin(AbstractSignRenderer.class)
public abstract class SignTextCullingMixin {
	@WrapWithCondition(method = "submit", at = @At(value = "INVOKE", ordinal = 0,
		target = "Lnet/minecraft/client/renderer/blockentity/AbstractSignRenderer;submitSignText(Lnet/minecraft/client/renderer/blockentity/state/SignRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/world/level/block/entity/SignText;)V"))
	private boolean pandorical$textFrontFacesCamera(AbstractSignRenderer<?> self, SignRenderState state, PoseStack poseStack,
			SubmitNodeCollector collector, SignText text) {
		return Culling.textFacesCamera(poseStack.last().pose(), true);
	}

	@WrapWithCondition(method = "submit", at = @At(value = "INVOKE", ordinal = 1,
		target = "Lnet/minecraft/client/renderer/blockentity/AbstractSignRenderer;submitSignText(Lnet/minecraft/client/renderer/blockentity/state/SignRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/world/level/block/entity/SignText;)V"))
	private boolean pandorical$textBackFacesCamera(AbstractSignRenderer<?> self, SignRenderState state, PoseStack poseStack,
			SubmitNodeCollector collector, SignText text) {
		return Culling.textFacesCamera(poseStack.last().pose(), false);
	}
}
