package justfatlard.pandorical.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import justfatlard.pandorical.client.render.ScreenOverlays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.UvMapping;
import net.minecraft.util.ARGB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Your first-person hand, faded to how much of it {@link ScreenOverlays} shows while you are
 * invisible. The game draws it translucent already, so a fainter colour is all it takes.
 */
@Mixin(AvatarRenderer.class)
public abstract class InvisibleHandFadedMixin {
	@WrapOperation(method = "submitHand", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/renderer/SubmitNodeCollector;submitModelPart(Lnet/minecraft/client/model/geom/ModelPart;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/rendertype/RenderType;IILnet/minecraft/client/renderer/texture/UvMapping;)V"))
	private void pandorical$faded(SubmitNodeCollector collector, ModelPart part, PoseStack poseStack, RenderType renderType,
			int light, int overlay, UvMapping uvMapping, Operation<Void> original) {
		var player = Minecraft.getInstance().player;
		if (player == null || !player.isInvisible()) {
			original.call(collector, part, poseStack, renderType, light, overlay, uvMapping);
			return;
		}
		collector.submitModelPart(part, poseStack, renderType, light, overlay, uvMapping, ARGB.white(ScreenOverlays.handWhileInvisible()));
	}
}
