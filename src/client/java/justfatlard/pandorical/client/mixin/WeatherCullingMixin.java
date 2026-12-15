package justfatlard.pandorical.client.mixin;

import justfatlard.pandorical.client.render.Culling;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The game gathers rain and snow all round the camera; those out of view are dropped before they are built. */
@Mixin(LevelRenderer.class)
public abstract class WeatherCullingMixin {
	@Shadow @Final private LevelRenderState levelRenderState;

	@Inject(method = "prepareTranslucents", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/renderer/WeatherEffectRenderer;prepare(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/client/renderer/state/level/WeatherRenderState;)V"))
	private void pandorical$cullWeather(CallbackInfo ci) {
		var frustum = levelRenderState.cameraRenderState.cullFrustum;
		Culling.weather(levelRenderState.weatherRenderState.rainColumns, frustum);
		Culling.weather(levelRenderState.weatherRenderState.snowColumns, frustum);
	}
}
