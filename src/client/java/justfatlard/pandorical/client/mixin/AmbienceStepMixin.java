package justfatlard.pandorical.client.mixin;

import justfatlard.pandorical.client.ambience.Ambience;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Each footstep vanilla plays for a player, so the ambience's step strands land on it exactly. */
@Mixin(Player.class)
public abstract class AmbienceStepMixin {
	@Inject(method = "playStepSound", at = @At("HEAD"))
	private void pandorical$stepped(BlockPos pos, BlockState state, CallbackInfo ci) {
		Ambience.stepped((Player) (Object) this);
	}
}
