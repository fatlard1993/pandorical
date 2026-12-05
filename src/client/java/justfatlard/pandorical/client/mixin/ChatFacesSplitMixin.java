package justfatlard.pandorical.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import justfatlard.pandorical.client.chat.ChatFaces;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

/**
 * Where chat splits a message into the lines it draws: one with a face wraps around the room for
 * it, and the line carrying the face is noted. Only chat's own split counts, not anyone else's.
 */
@Mixin(ChatComponent.class)
public abstract class ChatFacesSplitMixin {

	@WrapOperation(method = "addMessageToDisplayQueue", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/multiplayer/chat/GuiMessage;splitLines(Lnet/minecraft/client/gui/Font;I)Ljava/util/List;"))
	private List<FormattedCharSequence> pandorical$split(GuiMessage message, Font font, int width, Operation<List<FormattedCharSequence>> original) {
		return ChatFaces.split(message, font, width, narrower -> original.call(message, font, narrower));
	}
}
