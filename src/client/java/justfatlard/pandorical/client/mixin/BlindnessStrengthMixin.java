package justfatlard.pandorical.client.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import justfatlard.pandorical.client.render.ScreenOverlays;
import net.minecraft.client.renderer.fog.environment.BlindnessFogEnvironment;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;

/** How hard the world is darkened by blindness, as {@link ScreenOverlays} says. */
@Mixin(BlindnessFogEnvironment.class)
public abstract class BlindnessStrengthMixin {
	@WrapMethod(method = "getModifiedDarkness")
	private float pandorical$dark(LivingEntity entity, float darkness, float partialTicks, Operation<Float> original) {
		float vanilla = original.call(entity, darkness, partialTicks);
		return darkness + (vanilla - darkness) * ScreenOverlays.blindness();
	}
}
