package justfatlard.pandorical.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import justfatlard.pandorical.client.render.DarkLoading;
import java.util.function.IntSupplier;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.LoadingOverlay;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The Mojang splash in the dark loading colours, whatever the Monochrome Logo option says. */
@Mixin(LoadingOverlay.class)
public abstract class DarkLoadingOverlayMixin {
	@Shadow
	private float currentProgress;

	@WrapOperation(method = "extractRenderState", at = @At(value = "INVOKE",
		target = "Ljava/util/function/IntSupplier;getAsInt()I"))
	private int pandorical$background(IntSupplier background, Operation<Integer> original) {
		return DarkLoading.on() ? DarkLoading.BACKGROUND.get() : original.call(background);
	}

	@ModifyArg(method = "extractRenderState", index = 12, at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blit(Lnet/minecraft/client/gui/GuiPipeline;Lnet/minecraft/resources/Identifier;IIFFIIIIIII)V"))
	private int pandorical$logo(int color) {
		return DarkLoading.on() ? ARGB.multiply(color, DarkLoading.LOGO.get()) : color;
	}

	/** Vanilla's bar, fill and border in their own colours, with the unfilled part behind it. */
	@Inject(method = "extractProgressBar", at = @At("HEAD"), cancellable = true)
	private void pandorical$bar(GuiGraphicsExtractor graphics, int x0, int y0, int x1, int y1, float fade, CallbackInfo ci) {
		if (!DarkLoading.on()) return;
		int alpha = Math.round(fade * 255.0F);
		int behind = ARGB.color(alpha, DarkLoading.BAR_BACKGROUND.get());
		int bar = ARGB.color(alpha, DarkLoading.BAR.get());
		int border = ARGB.color(alpha, DarkLoading.BORDER.get());
		int width = Mth.ceil((x1 - x0 - 2) * currentProgress);
		graphics.fill(x0 + 1, y0 + 1, x1 - 1, y1 - 1, behind);
		graphics.fill(x0 + 2, y0 + 2, x0 + width, y1 - 2, bar);
		graphics.fill(x0 + 1, y0, x1 - 1, y0 + 1, border);
		graphics.fill(x0 + 1, y1, x1 - 1, y1 - 1, border);
		graphics.fill(x0, y0, x0 + 1, y1, border);
		graphics.fill(x1, y0, x1 - 1, y1, border);
		ci.cancel();
	}
}
