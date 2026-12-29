package justfatlard.pandorical.mixin;

import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.entity.Relative;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A player who was moved stands on nothing they stood on before. The game goes on naming the block
 * they left until they next move, in the level they are in now: whoever asks what is under them
 * then has the server make that place in the new level and wait for it.
 */
@Mixin(Entity.class)
public class ArrivalFootingMixin {
	@Shadow
	public Optional<BlockPos> mainSupportingBlockPos;

	@Inject(method = "teleportSetPosition(Lnet/minecraft/world/entity/PositionMoveRotation;Lnet/minecraft/world/entity/PositionMoveRotation;Ljava/util/Set;)V", at = @At("TAIL"))
	private void pandorical$leftBehind(PositionMoveRotation from, PositionMoveRotation to, Set<Relative> relatives, CallbackInfo callback) {
		if ((Object) this instanceof ServerPlayer) mainSupportingBlockPos = Optional.empty();
	}
}
