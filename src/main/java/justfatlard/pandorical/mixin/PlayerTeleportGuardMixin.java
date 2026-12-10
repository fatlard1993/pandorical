package justfatlard.pandorical.mixin;

import justfatlard.pandorical.realm.LeaveOffers;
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
 * doors-only realm's edge as a teleport to nowhere does. Out of one, a player held on a visit they
 * may leave is asked whether to leave it and go, the same teleport made once they are out; anyone
 * else is told why on the action bar.
 */
@Mixin(ServerPlayer.class)
public class PlayerTeleportGuardMixin {
	@Inject(method = "teleport(Lnet/minecraft/world/level/portal/TeleportTransition;)Lnet/minecraft/server/level/ServerPlayer;",
		at = @At("HEAD"), cancellable = true)
	private void pandorical$doorsOnly(TeleportTransition transition, CallbackInfoReturnable<ServerPlayer> callback) {
		ServerPlayer player = (ServerPlayer) (Object) this;
		Component refused = Visits.INSTANCE.teleportRefusal(player, transition.newLevel(), transition.position());
		if (refused == null) return;
		callback.setReturnValue(null);
		if (Visits.INSTANCE.offersLeave(player, transition.newLevel())
				&& Visits.INSTANCE.offerLeave(player, LeaveOffers.place(transition.newLevel(), transition.position()),
					now -> now.teleport(transition))) return;
		player.sendSystemMessage(refused, true);
	}
}
