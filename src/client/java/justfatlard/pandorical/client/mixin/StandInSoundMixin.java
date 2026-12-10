package justfatlard.pandorical.client.mixin;

import java.util.Optional;

import justfatlard.pandorical.client.content.StandInSounds;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.sounds.BlockSoundSet;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A stand-in sounds of the real block, not of the base it was built from: every step, hit, break,
 * fall and placement asks the state for its set here, and a stand-in's answer is the server's.
 */
@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class StandInSoundMixin {
	@Inject(method = "getSounds()Ljava/util/Optional;", at = @At("HEAD"), cancellable = true)
	private void pandorical$standInSound(CallbackInfoReturnable<Optional<ResourceKey<BlockSoundSet>>> cir) {
		Optional<ResourceKey<BlockSoundSet>> worn = StandInSounds.of((BlockState) (Object) this);
		if (worn != null) cir.setReturnValue(worn);
	}
}
