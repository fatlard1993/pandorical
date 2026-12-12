package justfatlard.pandorical.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import justfatlard.pandorical.client.render.ScreenOverlays;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightmapRenderStateExtractor;
import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The warden's darkness dimming and pulsing the light only as strongly as {@link ScreenOverlays} says. */
@Mixin(LightmapRenderStateExtractor.class)
public abstract class DarknessLightMixin {
	@WrapOperation(method = "extract", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/player/LocalPlayer;getEffectBlendFactor(Lnet/minecraft/core/Holder;F)F"))
	private float pandorical$strength(LocalPlayer player, Holder<MobEffect> effect, float partialTicks, Operation<Float> original) {
		return original.call(player, effect, partialTicks) * ScreenOverlays.effectStrength(effect);
	}
}
