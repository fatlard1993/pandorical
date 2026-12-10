package justfatlard.pandorical.client.mixin;

import justfatlard.pandorical.client.render.DarkLoading;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Loading a world on the splash's background; a nether or end portal keeps its own background. */
@Mixin(LevelLoadingScreen.class)
public abstract class DarkLevelLoadingScreenMixin {
	@Shadow
	private LevelLoadingScreen.Reason reason;

	@Inject(method = "extractBackground", at = @At("HEAD"), cancellable = true)
	private void pandorical$dark(GuiGraphicsExtractor graphics, CallbackInfo ci) {
		if (reason != LevelLoadingScreen.Reason.OTHER || !DarkLoading.on()) return;
		graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), DarkLoading.BACKGROUND.get());
		ci.cancel();
	}
}
