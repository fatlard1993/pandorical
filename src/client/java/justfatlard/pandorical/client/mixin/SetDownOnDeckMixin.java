package justfatlard.pandorical.client.mixin;

import justfatlard.pandorical.client.structure.StructureDecks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Getting up off a seat on a moving deck; see {@link StructureDecks#setDown}. After the answer has gone, which is to be the server's own figures. */
@Mixin(ClientPacketListener.class)
public abstract class SetDownOnDeckMixin {
	@Inject(method = "handleMovePlayer", at = @At("TAIL"))
	private void pandorical$setDownOnDeck(ClientboundPlayerPositionPacket packet, CallbackInfo ci) {
		if (Minecraft.getInstance().player != null) StructureDecks.setDown(Minecraft.getInstance().player);
	}
}
