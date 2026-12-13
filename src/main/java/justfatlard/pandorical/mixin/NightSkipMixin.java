package justfatlard.pandorical.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import justfatlard.pandorical.dream.Dreams;
import justfatlard.pandorical.sleep.SleepSpeed;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Who is asleep for the night skip: the level's dreamers count among its players and asleep, though
 * they are in their dream's world, so a night passes for them as for anyone in a bed. And with
 * sleeping speeding the night up, enough players asleep no longer skips it to morning, and vanilla's
 * "players sleeping" count, which says how many it would take to skip it and is sent only as someone
 * lies down or gets up, is left to the sped night's own count instead.
 */
@Mixin(ServerLevel.class)
public abstract class NightSkipMixin {

	@ModifyExpressionValue(method = "tick", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/server/players/SleepStatus;areEnoughSleeping(I)Z"))
	private boolean pandorical$dreamersLieDown(boolean enoughAsleep) {
		return Dreams.enoughAsleep((ServerLevel) (Object) this, enoughAsleep, false);
	}

	@ModifyExpressionValue(method = "tick", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/server/players/SleepStatus;areEnoughDeepSleeping(ILjava/util/List;)Z"))
	private boolean pandorical$speedInsteadOfSkip(boolean enoughAsleep) {
		ServerLevel level = (ServerLevel) (Object) this;
		return Dreams.enoughAsleep(level, enoughAsleep, true) && !SleepSpeed.replacesSkip(level);
	}

	@Inject(method = "announceSleepStatus", at = @At("HEAD"), cancellable = true)
	private void pandorical$ownCountInstead(CallbackInfo info) {
		if (SleepSpeed.replacesSkip((ServerLevel) (Object) this)) info.cancel();
	}
}
