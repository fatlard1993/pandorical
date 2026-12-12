package justfatlard.pandorical.client.mixin;

import justfatlard.pandorical.client.render.ScreenOverlays;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.environment.LavaFogEnvironment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** How far you see through lava, as {@link ScreenOverlays} says. */
@Mixin(LavaFogEnvironment.class)
public abstract class LavaSightMixin {
	@Inject(method = "setupFog", at = @At("TAIL"))
	private void pandorical$sight(FogData fog, Camera camera, ClientLevel level, float renderDistance, DeltaTracker deltaTracker, CallbackInfo ci) {
		int blocks = ScreenOverlays.lavaSight(camera.entity());
		if (blocks > 0) ScreenOverlays.seeTo(fog, 0F, Math.min(blocks, renderDistance));
	}
}
