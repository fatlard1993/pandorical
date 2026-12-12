package justfatlard.pandorical.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import justfatlard.pandorical.client.render.ScreenOverlays;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

/** Fire, water, the inside of a block and a totem's pop over the view, drawn as {@link ScreenOverlays} says. */
@Mixin(ScreenEffectRenderer.class)
public abstract class ScreenEffectOverlaysMixin {
	@WrapOperation(method = "submit", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/renderer/ScreenEffectRenderer;submitFire(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/texture/TextureAtlasSprite;)V"))
	private void pandorical$fire(PoseStack poseStack, SubmitNodeCollector collector, TextureAtlasSprite sprite, Operation<Void> original) {
		if (!ScreenOverlays.showFire()) return;
		poseStack.pushPose();
		poseStack.translate(0F, -ScreenOverlays.fireDrop(), 0F);
		original.call(poseStack, collector, sprite);
		poseStack.popPose();
	}

	@ModifyArg(method = "buildFireQuad", index = 8, at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/renderer/ScreenEffectRenderer;buildSpriteQuad(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lorg/joml/Matrix4f;Lnet/minecraft/client/renderer/texture/TextureAtlasSprite;FFFFFI)V"))
	private static int pandorical$fireColor(int color) {
		return ScreenOverlays.fireColor();
	}

	@WrapOperation(method = "submit", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/renderer/ScreenEffectRenderer;submitWater(Lnet/minecraft/client/renderer/state/level/PlayerRenderState$WaterOverlay;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;)V"))
	private void pandorical$water(PlayerRenderState.WaterOverlay water, PoseStack poseStack, SubmitNodeCollector collector, Operation<Void> original) {
		if (ScreenOverlays.showWater()) original.call(water, poseStack, collector);
	}

	@ModifyArg(method = "submit", index = 7, at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/renderer/ScreenEffectRenderer;submitBlockSprite(Lnet/minecraft/resources/Identifier;FFFFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;I)V"))
	private int pandorical$inBlock(int color) {
		return ScreenOverlays.inBlockColor();
	}

	@WrapOperation(method = "submit", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/renderer/ScreenEffectRenderer;renderItemActivationAnimation(Lnet/minecraft/client/renderer/state/level/PlayerRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;FLnet/minecraft/client/renderer/SubmitNodeCollector;)V"))
	private void pandorical$totem(ScreenEffectRenderer renderer, PlayerRenderState state, PoseStack poseStack, float partialTicks,
			SubmitNodeCollector collector, Operation<Void> original) {
		if (ScreenOverlays.totemScale() > 0F) original.call(renderer, state, poseStack, partialTicks, collector);
	}

	@ModifyArgs(method = "renderItemActivationAnimation", at = @At(value = "INVOKE",
		target = "Lcom/mojang/blaze3d/vertex/PoseStack;scale(FFF)V"))
	private void pandorical$totemSize(Args args) {
		float scale = ScreenOverlays.totemScale();
		for (int i = 0; i < 3; i++) args.set(i, args.<Float>get(i) * scale);
	}
}
