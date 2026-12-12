package justfatlard.pandorical.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import justfatlard.pandorical.client.render.ScreenOverlays;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.FogRenderer;
import net.minecraft.client.renderer.fog.environment.FogEnvironment;
import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.material.FogType;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

/**
 * Blindness and darkness fog weakened as {@link ScreenOverlays} says: blended with the fog that would
 * be there without the effect, so none of it leaves exactly the game's own view.
 */
@Mixin(FogRenderer.class)
public abstract class EffectFogStrengthMixin {
	@Shadow @Final private static List<FogEnvironment> FOG_ENVIRONMENTS;

	@Shadow
	protected abstract FogType getFogType(Camera camera);

	@WrapOperation(method = "setupFog", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/renderer/fog/environment/FogEnvironment;setupFog(Lnet/minecraft/client/renderer/fog/FogData;Lnet/minecraft/client/Camera;Lnet/minecraft/client/multiplayer/ClientLevel;FLnet/minecraft/client/DeltaTracker;)V"))
	private void pandorical$strength(FogEnvironment environment, FogData fog, Camera camera, ClientLevel level, float renderDistance,
			DeltaTracker deltaTracker, Operation<Void> original) {
		pandorical$apply(FOG_ENVIRONMENTS.indexOf(environment), fog, camera, level, renderDistance, deltaTracker, original);
	}

	private void pandorical$apply(int index, FogData fog, Camera camera, ClientLevel level, float renderDistance,
			DeltaTracker deltaTracker, Operation<Void> original) {
		FogEnvironment environment = FOG_ENVIRONMENTS.get(index);
		float strength = ScreenOverlays.effectFogStrength(environment);
		if (strength > 0F) original.call(environment, fog, camera, level, renderDistance, deltaTracker);
		if (strength >= 1F) return;
		FogType type = getFogType(camera);
		for (int next = index + 1; next < FOG_ENVIRONMENTS.size(); next++) {
			if (!FOG_ENVIRONMENTS.get(next).isApplicable(type, camera.entity())) continue;
			FogData without = new FogData();
			pandorical$apply(next, without, camera, level, renderDistance, deltaTracker, original);
			ScreenOverlays.blend(fog, without, strength);
			return;
		}
	}

	/** Darkness no longer keeps night vision from brightening the fog's colour once it is weakened. */
	@WrapOperation(method = "computeFogColor", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/entity/LivingEntity;hasEffect(Lnet/minecraft/core/Holder;)Z"))
	private boolean pandorical$fullStrength(LivingEntity entity, Holder<MobEffect> effect, Operation<Boolean> original) {
		return original.call(entity, effect) && ScreenOverlays.effectStrength(effect) >= 1F;
	}
}
