package justfatlard.pandorical.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import justfatlard.pandorical.client.cells.CellsView;
import justfatlard.pandorical.client.renderer.ClientBlockShapes;
import justfatlard.pandorical.client.structure.StructureMeshView;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockBehaviour;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A face set back from the edge of a whole block takes its light from the block beside it, and one of
 * a carved block from its own place, as a stair's tread does. Which it is, is asked of the state, which
 * says a carved block is whole; {@code dynamicShape} would not mend that, as chunks are drawn on threads
 * that cannot ask for the shape set there. Builds and structures number their blocks from places of their own.
 */
@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class BlockFaceLightMixin {
	@ModifyReturnValue(method = "isCollisionShapeFullBlock", at = @At("RETURN"))
	private boolean pandorical$carved(boolean original, @Local(argsOnly = true) BlockGetter level, @Local(argsOnly = true) BlockPos pos) {
		return original && !(ClientBlockShapes.open(pos) && level instanceof BlockAndTintGetter && !(level instanceof StructureMeshView) && !(level instanceof CellsView));
	}
}
