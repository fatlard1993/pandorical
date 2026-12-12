package justfatlard.pandorical.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import justfatlard.pandorical.api.SwingStyle;
import justfatlard.pandorical.client.animation.SwingDrawBack;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.world.entity.HumanoidArm;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The first-person hand drawn back by its swing style: lifted, drawn in toward the middle and tipped
 * back, before the game's own swing transform, which the style holds at rest through the wind-up.
 * The game's swing only ever moves the item forward and down, so a draw-back cannot come from its
 * progress alone.
 */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
public abstract class SwingStyleFirstPersonMixin {
	@Unique
	private float pandorical$drawBack;
	@Unique
	private @Nullable HumanoidArm pandorical$drawnBackArm;

	@Inject(method = "submitHandsWithItems", at = @At("HEAD"))
	private void pandorical$readDrawBack(float partialTicks, PoseStack poseStack, SubmitNodeCollector submitNodeCollector,
			PlayerRenderState playerState, FirstPersonHandsAndItemsRenderState state, CallbackInfo ci) {
		AvatarRenderState avatar = playerState.avatarRenderState;
		pandorical$drawBack = 0F;
		pandorical$drawnBackArm = null;
		if (avatar == null || avatar.currentSwing == null) return;
		pandorical$drawBack = ((SwingDrawBack) avatar).pandorical$getDrawBack();
		pandorical$drawnBackArm = avatar.currentSwing.hand().asArm(avatar.mainArm);
	}

	@Inject(method = "swingArmWithItem", at = @At("HEAD"))
	private void pandorical$drawBack(float animation, PoseStack poseStack, int invert, HumanoidArm arm, CallbackInfo ci) {
		if (pandorical$drawBack == 0F || arm != pandorical$drawnBackArm) return;
		float degrees = pandorical$drawBack * SwingStyle.FIRST_PERSON_SHARE;
		float share = degrees / 33F;
		// Raised and drawn in toward the middle, the head tipped back and turned in, so a pickaxe's
		// prong, an axe's blade and a shovel's blade all stay in view at the top of the wind-up.
		poseStack.translate(invert * -0.14F * share, 0.24F * share, -0.12F * share);
		poseStack.rotateDegrees(Axis.XP, degrees * 0.35F);
		poseStack.rotateDegrees(Axis.ZP, invert * degrees * 0.2F);
		poseStack.rotateDegrees(Axis.YP, invert * -degrees * 0.15F);
	}
}
