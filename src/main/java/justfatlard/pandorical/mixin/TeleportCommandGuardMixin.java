package justfatlard.pandorical.mixin;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import justfatlard.pandorical.realm.Visits;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.commands.LookAt;
import net.minecraft.server.commands.TeleportCommand;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Set;

/**
 * {@code /tp} does not cross a doors-only realm's edge: the command fails, saying why and naming the
 * way that does, rather than reporting a teleport that did not happen. Whoever typed it is the one
 * who can do something about it.
 */
@Mixin(TeleportCommand.class)
public class TeleportCommandGuardMixin {

	private static final DynamicCommandExceptionType PANDORICAL$REFUSED =
		new DynamicCommandExceptionType(reason -> (Component) reason);

	@Inject(method = "performTeleport", at = @At("HEAD"))
	private static void pandorical$doorsOnly(CommandSourceStack source, Entity victim, ServerLevel level,
			double x, double y, double z, Set<Relative> relatives, float yRot, float xRot, @Nullable LookAt lookAt,
			CallbackInfo callback) throws CommandSyntaxException {
		if (!(victim instanceof ServerPlayer player)) return;
		// x, y and z are the destination itself: the command works its relative offsets out after this.
		Component refused = Visits.INSTANCE.teleportRefusal(player, level, new Vec3(x, y, z));
		if (refused != null) throw PANDORICAL$REFUSED.create(refused);
	}
}
