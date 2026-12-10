package justfatlard.pandorical.client.mixin;

import justfatlard.pandorical.client.render.DarkLoading;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.client.gui.screens.ProgressScreen;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The splash's background behind the screens between worlds: connecting, saving, and the messages
 * and progress shown on the way. GenericMessageScreen draws its own background, so it is a target
 * of its own.
 */
@Mixin({Screen.class, GenericMessageScreen.class})
public abstract class DarkLoadingScreenMixin {
	@Inject(method = "extractBackground", at = @At("HEAD"), cancellable = true)
	private void pandorical$dark(GuiGraphicsExtractor graphics, CallbackInfo ci) {
		Object self = this;
		if (!(self instanceof ConnectScreen || self instanceof ProgressScreen || self instanceof GenericMessageScreen)) return;
		if (!DarkLoading.on()) return;
		graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), DarkLoading.BACKGROUND.get());
		ci.cancel();
	}
}
