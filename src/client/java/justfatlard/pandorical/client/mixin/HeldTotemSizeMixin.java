package justfatlard.pandorical.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import justfatlard.pandorical.client.render.ScreenOverlays;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A totem held in first person drawn at the size {@link ScreenOverlays} says, shrunk toward the hand. */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
public abstract class HeldTotemSizeMixin {
	@WrapOperation(method = "submitArmWithItem", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V"))
	private void pandorical$size(ItemStackRenderState item, PoseStack poseStack, SubmitNodeCollector collector, int light, int overlay, int outline,
			Operation<Void> original, PlayerRenderState playerState, FirstPersonHandsAndItemsRenderState state, float partialTicks, float xRot,
			InteractionHand hand, float attack, ItemStack itemStack) {
		float scale = ScreenOverlays.heldScale(itemStack);
		if (scale >= 1F) {
			original.call(item, poseStack, collector, light, overlay, outline);
		} else if (scale > 0F) {
			poseStack.pushPose();
			poseStack.scale(scale, scale, scale);
			original.call(item, poseStack, collector, light, overlay, outline);
			poseStack.popPose();
		}
	}
}
