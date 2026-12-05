package justfatlard.pandorical.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.brigadier.suggestion.Suggestion;
import justfatlard.pandorical.client.chat.ChatFaces;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.Rect2i;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * The command suggestions list: an online player's name gets their face left of it, the row's
 * background widened to take it in, and the list moved right when the face would fall off screen.
 */
@Mixin(targets = "net.minecraft.client.gui.components.CommandSuggestions$SuggestionsList")
public abstract class ChatFacesSuggestionsMixin {
	@Shadow @Final private Rect2i rect;
	@Shadow @Final private List<Suggestion> suggestionList;

	@Inject(method = "<init>", at = @At("RETURN"))
	private void pandorical$room(CallbackInfo ci) {
		int room = ChatFaces.suggestionRoom(suggestionList, rect.getX());
		if (room > 0) rect.setPosition(rect.getX() + room, rect.getY());
	}

	/** The fifth fill is each row's background, drawn just before its suggestion's text. */
	@WrapOperation(method = "extractRenderState", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;fill(IIIII)V", ordinal = 4))
	private void pandorical$face(GuiGraphicsExtractor graphics, int x0, int y0, int x1, int y1, int color,
			Operation<Void> original, @Local Suggestion suggestion) {
		java.util.UUID player = ChatFaces.suggestedPlayer(suggestion.getText());
		original.call(graphics, player == null ? x0 : ChatFaces.suggestionLeft(x0), y0, x1, y1, color);
		if (player != null) ChatFaces.drawSuggestionFace(graphics, player, x0, y0);
	}
}
