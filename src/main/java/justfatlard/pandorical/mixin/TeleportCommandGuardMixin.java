package justfatlard.pandorical.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import justfatlard.pandorical.realm.LeaveOffers;
import justfatlard.pandorical.realm.Visits;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.commands.CommandResponseTracker;
import net.minecraft.server.commands.LookAt;
import net.minecraft.server.commands.TeleportCommand;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Collection;
import java.util.Set;

/**
 * {@code /tp} does not cross a doors-only realm's edge. Out of one, a player held on a visit they may
 * leave is asked whether to leave it and go, and whoever sent them is told so; anything else fails,
 * saying why and naming the way that does, rather than reporting a teleport that did not happen.
 */
@Mixin(TeleportCommand.class)
public class TeleportCommandGuardMixin {

	@Unique
	private static final DynamicCommandExceptionType PANDORICAL$REFUSED =
		new DynamicCommandExceptionType(reason -> (Component) reason);

	/** For the one command running: how many it moved or asked, how many of them it asked, and to whom it sends them. */
	@Unique private static int pandorical$tried;
	@Unique private static int pandorical$asked;
	@Unique private static @Nullable Component pandorical$toWhom;

	@Inject(method = "teleportToPos", at = @At("HEAD"))
	private static void pandorical$toPlace(CallbackInfoReturnable<Integer> callback) {
		pandorical$tried = 0;
		pandorical$asked = 0;
		pandorical$toWhom = null;
	}

	@Inject(method = "teleportToEntity", at = @At("HEAD"))
	private static void pandorical$toEntity(CommandSourceStack source, Collection<? extends Entity> entities, Entity destination,
			CallbackInfoReturnable<Integer> callback) {
		pandorical$tried = 0;
		pandorical$asked = 0;
		pandorical$toWhom = destination.getDisplayName();
	}

	@Inject(method = "performTeleport", at = @At("HEAD"), cancellable = true)
	private static void pandorical$doorsOnly(CommandSourceStack source, Entity victim, ServerLevel level,
			double x, double y, double z, Set<Relative> relatives, float yRot, float xRot, @Nullable LookAt lookAt,
			CallbackInfo callback) throws CommandSyntaxException {
		pandorical$tried++;
		if (!(victim instanceof ServerPlayer player)) return;
		// x, y and z are the destination itself: the command works its relative offsets out after this.
		// Across worlds no position is relative, and the facing it ends with is yRot and xRot either way.
		Vec3 at = new Vec3(x, y, z);
		Component refused = Visits.INSTANCE.teleportRefusal(player, level, at);
		if (refused == null) return;

		if (Visits.INSTANCE.offersLeave(player, level)) {
			boolean self = source.getEntity() == player;
			Component realm = Visits.INSTANCE.realmName(player);
			Component destination = pandorical$toWhom != null ? pandorical$toWhom : LeaveOffers.place(level, at);
			if (Visits.INSTANCE.offerLeave(player, self ? null : pandorical$asker(source), destination,
					now -> pandorical$land(source, now, level, x, y, z, yRot, xRot, lookAt))) {
				pandorical$asked++;
				if (!self) source.sendSuccess(() -> Component.literal("Asked ").append(player.getDisplayName())
					.append(" to leave ").append(realm).append(" first"), false);
				callback.cancel();
				return;
			}
		}
		throw PANDORICAL$REFUSED.create(refused);
	}

	/** "Teleported Benny to ..." is not said of a player who was only asked. */
	@WrapOperation(method = {"teleportToPos", "teleportToEntity"}, at = @At(value = "INVOKE",
		target = "Lnet/minecraft/server/commands/CommandResponseTracker;sendFeedback(Lnet/minecraft/commands/CommandSourceStack;ZLnet/minecraft/server/commands/CommandResponseTracker$MessagesWithArg;Ljava/lang/Object;)I"))
	private static int pandorical$onlyAsked(CommandResponseTracker<?> tracker, CommandSourceStack source, boolean broadcast,
			CommandResponseTracker.MessagesWithArg<?, ?> messages, Object argument, Operation<Integer> original) {
		if (pandorical$asked > 0 && pandorical$asked == pandorical$tried) return pandorical$tried;
		return original.call(tracker, source, broadcast, messages, argument);
	}

	/** Who sent the command, as the player is told it: a player, a named entity, the console. */
	@Unique
	private static @Nullable Component pandorical$asker(CommandSourceStack source) {
		if (source.getEntity() != null) return source.getEntity().getDisplayName();
		String name = source.getTextName();
		// A command block nobody named is "@", which says nothing to the player.
		return name.isBlank() || name.equals("@") ? null : Component.literal(name);
	}

	/** The command's teleport made again once they are out, as {@code performTeleport} makes it. */
	@Unique
	private static void pandorical$land(CommandSourceStack source, ServerPlayer player, ServerLevel level,
			double x, double y, double z, float yRot, float xRot, @Nullable LookAt lookAt) {
		if (!player.teleportTo(level, x, y, z, Set.of(), Mth.wrapDegrees(yRot), Mth.wrapDegrees(xRot), true)) return;
		if (lookAt != null) lookAt.perform(source, player);
		if (!player.isFallFlying()) {
			player.setDeltaMovement(player.getDeltaMovement().multiply(1.0, 0.0, 1.0));
			player.setOnGround(true);
		}
	}
}
