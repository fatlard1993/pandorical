package justfatlard.pandorical.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import justfatlard.pandorical.client.render.ScreenOverlays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.Hud;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** A worn pumpkin or any worn item the player gave an overlay, the spyglass, powdered snow and a nether portal over the HUD, drawn as {@link ScreenOverlays} says. */
@Mixin(Hud.class)
public abstract class HudOverlaysMixin {
	private static final String TEXTURE_OVERLAY =
		"Lnet/minecraft/client/gui/Hud;extractTextureOverlay(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/resources/Identifier;F)V";

	@Shadow @Final private Minecraft minecraft;

	@ModifyArg(method = "extractCameraOverlays", index = 2, at = @At(value = "INVOKE", target = TEXTURE_OVERLAY, ordinal = 0))
	private float pandorical$worn(float alpha) {
		// An item with an overlay of the player's own choosing shows that instead.
		if (ScreenOverlays.wornOverlay(minecraft.player.getItemBySlot(EquipmentSlot.HEAD)) != null) return 0F;
		return alpha * ScreenOverlays.wornOpacity();
	}

	@Inject(method = "extractCameraOverlays", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;getTicksFrozen()I"))
	private void pandorical$wornByItem(GuiGraphicsExtractor graphics, CallbackInfo ci) {
		LocalPlayer player = minecraft.player;
		if (!minecraft.options.getCameraType().isFirstPerson() || player.isScoping()) return;
		ScreenOverlays.WornOverlay overlay = ScreenOverlays.wornOverlay(player.getItemBySlot(EquipmentSlot.HEAD));
		if (overlay == null) return;
		float opacity = ScreenOverlays.wornOpacity();
		int width = graphics.guiWidth(), height = graphics.guiHeight();
		if (overlay.color() != null) {
			int color = overlay.color();
			graphics.fill(GuiPipeline.DEFAULT, 0, 0, width, height, ARGB.color(Math.round(ARGB.alpha(color) * opacity), color));
		} else if (overlay.texture() != null) {
			graphics.blit(GuiPipeline.TEXTURED, overlay.texture(), 0, 0, 0F, 0F, width, height, width, height, ARGB.white(opacity));
		}
	}

	@ModifyArg(method = "extractCameraOverlays", index = 2, at = @At(value = "INVOKE", target = TEXTURE_OVERLAY, ordinal = 1))
	private float pandorical$freezing(float alpha) {
		return alpha * ScreenOverlays.freezingOpacity();
	}

	@WrapOperation(method = "extractSpyglassOverlay", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blit(Lnet/minecraft/client/gui/GuiPipeline;Lnet/minecraft/resources/Identifier;IIFFIIII)V"))
	private void pandorical$scope(GuiGraphicsExtractor graphics, GuiPipeline pipeline, Identifier texture, int x, int y,
			float u, float v, int width, int height, int textureWidth, int textureHeight, Operation<Void> original) {
		graphics.blit(pipeline, texture, x, y, u, v, width, height, textureWidth, textureHeight, ARGB.white(ScreenOverlays.spyglassOpacity()));
	}

	@ModifyArg(method = "extractSpyglassOverlay", index = 5, at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;fill(Lnet/minecraft/client/gui/GuiPipeline;IIIII)V"))
	private int pandorical$scopeSurround(int color) {
		return ScreenOverlays.spyglassBackground();
	}

	@ModifyArg(method = "extractPortalOverlay", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/ARGB;white(F)I"))
	private float pandorical$portal(float alpha) {
		return alpha * ScreenOverlays.portalOpacity();
	}
}
