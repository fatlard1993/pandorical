package justfatlard.pandorical.client.mixin;

import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** How far over a dead one of its kind is turned: onto its side, or a spider onto its back. */
@Mixin(LivingEntityRenderer.class)
public interface FlipDegreesInvoker {
	@Invoker("getFlipDegrees")
	float pandorical$flipDegrees();
}
