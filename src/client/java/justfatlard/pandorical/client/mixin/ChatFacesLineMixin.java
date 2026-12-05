package justfatlard.pandorical.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import justfatlard.pandorical.client.chat.ChatFaces;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Where chat draws, or only measures for clicks, each line: with its face, and moved over for it
 * when faces start the line, so a click lands on the same text the eye sees.
 */
@Mixin(targets = "net.minecraft.client.gui.components.ChatComponent$1")
public abstract class ChatFacesLineMixin {

	@WrapOperation(method = "accept", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/gui/components/ChatComponent$ChatGraphicsAccess;handleMessage(IFLnet/minecraft/util/FormattedCharSequence;)Z"))
	private boolean pandorical$face(@org.spongepowered.asm.mixin.injection.Coerce Object access, int y, float opacity, FormattedCharSequence text,
			Operation<Boolean> original, @Local(argsOnly = true) GuiMessage.Line line) {
		return original.call(access, y, opacity, ChatFaces.line(line, y, opacity, justfatlard.pandorical.client.chat.ChatGraphics.of(access)));
	}

	/** A line moved over for a face has its tag icon moved over with it, so the two do not overlap. */
	@ModifyArg(method = "accept", index = 0, at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/gui/components/ChatComponent$ChatGraphicsAccess;handleTagIcon(IIZLnet/minecraft/client/multiplayer/chat/GuiMessageTag;Lnet/minecraft/client/multiplayer/chat/GuiMessageTag$Icon;)V"))
	private int pandorical$tagIcon(int left, @Local(argsOnly = true) GuiMessage.Line line) {
		return ChatFaces.tagIconLeft(line, left);
	}
}
