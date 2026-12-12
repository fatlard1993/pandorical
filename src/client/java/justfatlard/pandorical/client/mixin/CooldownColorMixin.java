package justfatlard.pandorical.client.mixin;

import justfatlard.pandorical.client.render.ScreenOverlays;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** The shade over an item on cooldown, in the colour {@link ScreenOverlays} says. */
@Mixin(GuiGraphicsExtractor.class)
public abstract class CooldownColorMixin {
	@ModifyArg(method = "itemCooldown", index = 5, at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;fill(Lnet/minecraft/client/gui/GuiPipeline;IIIII)V"))
	private int pandorical$cooldown(int color) {
		return ScreenOverlays.cooldownColor();
	}
}
