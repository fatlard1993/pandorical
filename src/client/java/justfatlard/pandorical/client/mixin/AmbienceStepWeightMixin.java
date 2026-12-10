package justfatlard.pandorical.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import justfatlard.pandorical.client.ambience.Ambience;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.sounds.BlockSoundSet;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The player's own footsteps with weight in them: the block's sounds handed back louder and lower
 * as the ambience says. Vanilla plays the step from inside a lambda, so the volume and pitch are
 * carried in on the sound set it reads.
 */
@Mixin(Entity.class)
public abstract class AmbienceStepWeightMixin {
	@WrapOperation(method = {"playStepSound", "playCombinationStepSounds", "playMuffledStepSound"}, at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/level/block/state/BlockState;getSounds(Lnet/minecraft/world/level/LevelReader;)Lnet/minecraft/world/level/block/sounds/BlockSoundSet;"))
	private BlockSoundSet pandorical$weight(BlockState state, LevelReader level, Operation<BlockSoundSet> original) {
		BlockSoundSet sounds = original.call(state, level);
		if (!((Object) this instanceof Player player)) return sounds;
		float volume = Ambience.stepVolume(player), pitch = Ambience.stepPitch(player);
		if (volume == 1.0F && pitch == 1.0F) return sounds;
		return new BlockSoundSet(sounds.volume() * volume, sounds.pitch() * pitch,
			sounds.breakSound(), sounds.stepSound(), sounds.placeSound(), sounds.hitSound(), sounds.fallSound());
	}
}
