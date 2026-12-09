package justfatlard.pandorical.client.mixin;

import justfatlard.pandorical.client.skin.SkinOverrides;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.world.entity.player.PlayerSkin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The player list's skin, which the tab list, the Other Players and friends screens and the spectator menu draw faces
 * from, and which a player in the world wears when they have an entry.
 */
@Mixin(PlayerInfo.class)
public abstract class PlayerInfoSkinOverrideMixin {

	@Inject(method = "getSkin", at = @At("RETURN"), cancellable = true)
	private void pandorical$wearOverride(CallbackInfoReturnable<PlayerSkin> cir) {
		PlayerInfo self = (PlayerInfo) (Object) this;

		PlayerSkin worn = SkinOverrides.forPlayer(self.getProfile().id(), cir.getReturnValue());
		if (worn != null) cir.setReturnValue(worn);
	}
}
