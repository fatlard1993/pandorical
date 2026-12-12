package justfatlard.pandorical.client.mixin;

import justfatlard.pandorical.client.render.ScreenOverlays;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.environment.WaterFogEnvironment;
import net.minecraft.world.attribute.EnvironmentAttributes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * How far you see under water, as {@link ScreenOverlays} says: a multiple of the water's own full
 * sight, skipping the slow clearing after a dive.
 */
@Mixin(WaterFogEnvironment.class)
public abstract class WaterSightMixin {
	@Inject(method = "setupFog", at = @At("TAIL"))
	private void pandorical$sight(FogData fog, Camera camera, ClientLevel level, float renderDistance, DeltaTracker deltaTracker, CallbackInfo ci) {
		float times = ScreenOverlays.waterSight(camera.entity());
		if (times <= 1F) return;
		float full = camera.attributeProbe().getValue(EnvironmentAttributes.WATER_FOG_END_DISTANCE, deltaTracker.getGameTimeDeltaPartialTick(false));
		ScreenOverlays.seeTo(fog, fog.environmentalStart, Math.min(full * times, renderDistance));
	}
}
