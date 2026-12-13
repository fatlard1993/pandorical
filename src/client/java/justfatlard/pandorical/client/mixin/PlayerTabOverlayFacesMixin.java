package justfatlard.pandorical.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import justfatlard.pandorical.client.listing.ListedPlayers;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Faces and colours in the player list; see {@link ListedPlayers}. */
@Mixin(PlayerTabOverlay.class)
abstract class PlayerTabOverlayFacesMixin {
	@WrapOperation(method = "extractContents", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/multiplayer/ClientPacketListener;onlineMode()Z"))
	private boolean pandorical$facesAlways(ClientPacketListener listener, Operation<Boolean> original) {
		return true;
	}

	@WrapOperation(method = "extractContents", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/gui/components/PlayerFaceExtractor;extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/resources/Identifier;IIIZZI)V"))
	private void pandorical$faceCounted(GuiGraphicsExtractor graphics, Identifier skin, int x, int y, int size, boolean hat, boolean upsideDown, int color, Operation<Void> original) {
		ListedPlayers.faceDrawn();
		original.call(graphics, skin, x, y, size, hat, upsideDown, color);
	}

	@ModifyReturnValue(method = "getNameForDisplay", at = @At("RETURN"))
	private Component pandorical$colored(Component name, PlayerInfo info) {
		return ListedPlayers.colored(info.getProfile().id(), name);
	}
}
