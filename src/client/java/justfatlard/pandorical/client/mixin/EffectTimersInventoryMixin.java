package justfatlard.pandorical.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import justfatlard.pandorical.client.render.EffectTimers;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.EffectsInInventory;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffectInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Just before the inventory's effect list draws each effect's icon, its timer bar, placed in the entry 7px out from the icon. */
@Mixin(EffectsInInventory.class)
public abstract class EffectTimersInventoryMixin {

	@WrapOperation(method = "extractEffects", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blitSprite(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIII)V"))
	private void pandorical$effectTimer(GuiGraphicsExtractor graphics, RenderPipeline pipeline, Identifier sprite, int x, int y, int width, int height,
			Operation<Void> original, @Local MobEffectInstance effect, @Local(name = "textureWidth") int textureWidth) {
		EffectTimers.drawInventory(graphics, effect, x - 7, y - 7, textureWidth);
		original.call(graphics, pipeline, sprite, x, y, width, height);
	}
}
