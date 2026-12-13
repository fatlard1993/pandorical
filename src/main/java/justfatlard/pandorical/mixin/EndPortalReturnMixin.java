package justfatlard.pandorical.mixin;

import justfatlard.pandorical.portal.EndReturn;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EndPortalBlock;
import net.minecraft.world.level.portal.TeleportTransition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EndPortalBlock.class)
public abstract class EndPortalReturnMixin {

	@Inject(method = "getPortalDestination", at = @At("HEAD"), cancellable = true)
	private void pandorical$backTheWayIn(ServerLevel level, Entity entity, BlockPos pos,
			CallbackInfoReturnable<TeleportTransition> cir) {
		if (level.dimension() != Level.END || !(entity instanceof ServerPlayer player)) return;
		TeleportTransition home = EndReturn.home(level, player);
		if (home != null) cir.setReturnValue(home);
	}

	@Inject(method = "getPortalDestination", at = @At("RETURN"))
	private void pandorical$rememberTheWayIn(ServerLevel level, Entity entity, BlockPos pos,
			CallbackInfoReturnable<TeleportTransition> cir) {
		if (cir.getReturnValue() != null && entity instanceof ServerPlayer player) EndReturn.remember(level, player, pos);
	}
}
