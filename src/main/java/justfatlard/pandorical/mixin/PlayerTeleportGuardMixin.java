package justfatlard.pandorical.mixin;

import justfatlard.pandorical.realm.Visits;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.portal.TeleportTransition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Every other teleport (a mod's teleport menu, a trip to the last death, a portal) fails at a
 * doors-only realm's edge as a teleport to nowhere does, and the player is told why.
 */
@Mixin(ServerPlayer.class)
public class PlayerTeleportGuardMixin {
	@Inject(method = "teleport(Lnet/minecraft/world/level/portal/TeleportTransition;)Lnet/minecraft/server/level/ServerPlayer;",
		at = @At("HEAD"), cancellable = true)
	private void pandorical$doorsOnly(TeleportTransition transition, CallbackInfoReturnable<ServerPlayer> callback) {
		ServerPlayer player = (ServerPlayer) (Object) this;
		Component refused = Visits.INSTANCE.teleportRefusal(player, transition.newLevel(), transition.position());
		if (refused == null) return;
		player.sendSystemMessage(refused, true);
		callback.setReturnValue(null);
	}
}
