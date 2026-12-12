package justfatlard.pandorical.client.mixin;

import justfatlard.pandorical.client.animation.SwingContinuation;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Each swing remembers whether it began while the last one was still under way. Every start goes
 * through here, the player's own and those told by the server for anyone else, and the swing held
 * as the last one is not cleared until it has run its course, so "still under way" is the game's
 * own measure.
 */
@Mixin(LivingEntity.SwingState.class)
public abstract class SwingContinuationMixin implements SwingContinuation {
	@Shadow
	private LivingEntity.@Nullable SwingDescription currentSwing;

	@Unique
	private boolean pandorical$continues;

	@Inject(method = "start", at = @At("HEAD"))
	private void pandorical$noteContinuation(CallbackInfo ci) {
		this.pandorical$continues = this.currentSwing != null;
	}

	@Override
	public boolean pandorical$continues() {
		return this.pandorical$continues;
	}
}
