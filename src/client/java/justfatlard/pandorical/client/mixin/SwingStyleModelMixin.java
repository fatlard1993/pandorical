package justfatlard.pandorical.client.mixin;

import justfatlard.pandorical.client.animation.SwingDrawBack;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.world.entity.HumanoidArm;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The swinging arm drawn back by its swing style, lifted over the shoulder and a little out, on top
 * of whatever the game's swing has done to it: nothing through the wind-up, where the style holds
 * the game's swing at rest.
 */
@Mixin(HumanoidModel.class)
public abstract class SwingStyleModelMixin {
	@Shadow
	@Final
	public ModelPart rightArm;
	@Shadow
	@Final
	public ModelPart leftArm;

	// Every return, not the tail: the game returns early when its swing is at 0, which is the whole
	// of the wind-up.
	@Inject(method = "setupAttackAnimation", at = @At("RETURN"))
	private void pandorical$drawBack(HumanoidRenderState state, CallbackInfo ci) {
		float degrees = ((SwingDrawBack) state).pandorical$getDrawBack();
		if (degrees == 0F || state.currentSwing == null) return;
		HumanoidArm arm = state.currentSwing.hand().asArm(state.mainArm);
		float radians = degrees * ((float) Math.PI / 180F);
		ModelPart swinging = arm == HumanoidArm.LEFT ? leftArm : rightArm;
		float side = arm == HumanoidArm.LEFT ? -1F : 1F;
		swinging.xRot -= radians;
		swinging.zRot += side * radians * 0.12F;
	}
}
