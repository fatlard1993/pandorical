package justfatlard.pandorical.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import justfatlard.pandorical.client.render.ScreenOverlays;
import net.minecraft.client.Camera;
import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The sky hidden by blindness or darkness only at their full strength; weakened, their fog covers it. */
@Mixin(Camera.class)
public abstract class EffectSkyMixin {
	@WrapOperation(method = "extractRenderState", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/entity/LivingEntity;hasEffect(Lnet/minecraft/core/Holder;)Z"))
	private boolean pandorical$blocksSky(LivingEntity entity, Holder<MobEffect> effect, Operation<Boolean> original) {
		return original.call(entity, effect) && ScreenOverlays.effectStrength(effect) >= 1F;
	}
}
