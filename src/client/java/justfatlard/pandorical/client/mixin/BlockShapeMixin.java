package justfatlard.pandorical.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import justfatlard.pandorical.client.renderer.ClientBlockShapes;
import justfatlard.pandorical.client.structure.StructureMeshView;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A position the server gave a shape of its own is that shape on this client: walked against,
 * stood on and aimed at. The integrated server runs in this same process and asks these too, so
 * only the client's own thread is answered. Air is never given one: a block this client has
 * already predicted broken must not stay solid until the server's word arrives.
 *
 * <p>These are the hottest shape calls in the game, on both threads, so the answer replaces the
 * return value instead of cancelling at the head: a cancellable inject would build a callback
 * object on every call before the one-flag bail-out, and this builds nothing.
 */
@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class BlockShapeMixin {
	@ModifyReturnValue(method = "getShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/shapes/CollisionContext;)Lnet/minecraft/world/phys/shapes/VoxelShape;",
		at = @At("RETURN"))
	private VoxelShape pandorical$shape(VoxelShape original, @Local(argsOnly = true) BlockPos pos) {
		return pandorical$answer(this, pos, original);
	}

	@ModifyReturnValue(method = "getCollisionShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/shapes/CollisionContext;)Lnet/minecraft/world/phys/shapes/VoxelShape;",
		at = @At("RETURN"))
	private VoxelShape pandorical$collision(VoxelShape original, @Local(argsOnly = true) BlockPos pos) {
		return pandorical$answer(this, pos, original);
	}

	@ModifyReturnValue(method = "getCollisionShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/phys/shapes/VoxelShape;",
		at = @At("RETURN"))
	private VoxelShape pandorical$plainCollision(VoxelShape original, @Local(argsOnly = true) BlockPos pos) {
		return pandorical$answer(this, pos, original);
	}

	/**
	 * As for any block of the game, only a whole one darkens the faces beside it. The state alone says
	 * a carved block is whole. A structure's own blocks are asked about by their places aboard, not the world's.
	 */
	@ModifyReturnValue(method = "getShadeBrightness", at = @At("RETURN"))
	private float pandorical$shadow(float original, @Local(argsOnly = true) BlockGetter level, @Local(argsOnly = true) BlockPos pos) {
		return original < 1.0F && !(level instanceof StructureMeshView) && ClientBlockShapes.open(pos) ? 1.0F : original;
	}

	private static VoxelShape pandorical$answer(Object self, BlockPos pos, VoxelShape original) {
		if (!ClientBlockShapes.any || ((BlockBehaviour.BlockStateBase) self).isAir()) return original;
		VoxelShape shape = ClientBlockShapes.at(pos);
		return shape != null ? shape : original;
	}
}
