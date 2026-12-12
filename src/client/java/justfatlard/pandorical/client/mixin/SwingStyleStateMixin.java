package justfatlard.pandorical.client.mixin;

import justfatlard.pandorical.api.SwingStyle;
import justfatlard.pandorical.client.animation.ClientSwingStyles;
import justfatlard.pandorical.client.animation.SwingDrawBack;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A swing in a style: the game's swing progress read through the style's curve, and the arm's
 * draw-back beside it. Both views read this state, the first-person hands as well as the model, so
 * the one change shows in each.
 */
@Mixin(ArmedEntityRenderState.class)
public abstract class SwingStyleStateMixin implements SwingDrawBack {
	@Unique
	private float pandorical$drawBack;

	@Override
	public void pandorical$setDrawBack(float degrees) {
		this.pandorical$drawBack = degrees;
	}

	@Override
	public float pandorical$getDrawBack() {
		return this.pandorical$drawBack;
	}

	@Inject(method = "extractArmedEntityRenderState", at = @At("TAIL"))
	private static void pandorical$styleSwing(LivingEntity entity, ArmedEntityRenderState state,
			ItemModelResolver itemModelResolver, float partialTicks, CallbackInfo ci) {
		SwingStyle style = state.swingAnimation > 0F ? ClientSwingStyles.styleOf(entity) : null;
		if (style == null) {
			((SwingDrawBack) state).pandorical$setDrawBack(0F);
			return;
		}
		float raw = state.swingAnimation;
		state.swingAnimation = style.progress(raw);
		((SwingDrawBack) state).pandorical$setDrawBack(style.cockDegrees(raw));
	}
}
