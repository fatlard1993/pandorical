package justfatlard.pandorical.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import justfatlard.pandorical.client.render.EffectTimers;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffectInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Around the HUD's draw of each effect's icon (the tinted call, not the frame's): its timer bar just
 * before, so the icon sits on it, and its text just after, so the text sits on the icon. Both are
 * placed in the 24px frame, 3px out from the icon.
 */
@Mixin(Hud.class)
public abstract class EffectTimersHudMixin {

	@WrapOperation(method = "extractEffects", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blitSprite(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIIII)V"))
	private void pandorical$effectTimer(GuiGraphicsExtractor graphics, RenderPipeline pipeline, Identifier sprite, int x, int y, int width, int height, int color,
			Operation<Void> original, @Local MobEffectInstance effect) {
		EffectTimers.drawHud(graphics, effect, x - 3, y - 3);
		original.call(graphics, pipeline, sprite, x, y, width, height, color);
		EffectTimers.drawHudText(graphics, effect, x - 3, y - 3);
	}
}
