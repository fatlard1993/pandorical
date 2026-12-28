package justfatlard.pandorical.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import justfatlard.pandorical.client.renderer.ClientBlockShapes;
import justfatlard.pandorical.client.structure.StructureMeshView;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockBehaviour;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Ahead of Iris's hook on the same method (priority 990), which returns early with what it was
 * handed whether or not a shader pack is on: one applied after it is never reached.
 */
@Mixin(value = BlockBehaviour.BlockStateBase.class, priority = 900)
public abstract class BlockShadowMixin {
	/**
	 * As for any block of the game, only a whole one darkens the faces beside it. The state alone says
	 * a carved block is whole. A structure's own blocks are asked about by their places aboard, not the world's.
	 * Those of one drawn small are the parts of a block, which in the game's own stairs or fences cast nothing on each other.
	 */
	@ModifyReturnValue(method = "getShadeBrightness", at = @At("RETURN"))
	private float pandorical$shadow(float original, @Local(argsOnly = true) BlockGetter level, @Local(argsOnly = true) BlockPos pos) {
		if (original >= 1.0F) return original;
		if (level instanceof StructureMeshView aboard) return aboard.small() ? 1.0F : original;
		return ClientBlockShapes.open(pos) ? 1.0F : original;
	}
}
