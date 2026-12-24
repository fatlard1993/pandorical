package justfatlard.pandorical.shape;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * What an aim hits when a block sunk onto a slab reaches down into the slab's own space. Vanilla's
 * ray tests a block only while passing through its own position, so a look that enters low, through
 * the side of deep snow on a slab, never asked the snow and hit the slab behind it.
 */
public final class SunkAim {
	private SunkAim() {}

	/** The sunk block the look from {@code from} to {@code to} meets before {@code hit}, or {@code hit}. */
	public static BlockHitResult nearest(BlockGetter level, CollisionContext looker, Vec3 from, Vec3 to, BlockHitResult hit) {
		Vec3 end = hit.getType() == HitResult.Type.MISS ? to : hit.getLocation();
		BlockHitResult sunk = BlockGetter.traverseBlocks(from, end, looker, (ctx, pos) -> {
			if (!(level.getBlockState(pos).getBlock() instanceof SlabBlock)) return null;
			BlockPos above = pos.above();
			BlockState state = level.getBlockState(above);
			if (state.isAir()) return null;
			VoxelShape shape = state.getShape(level, above, ctx);
			if (shape.isEmpty() || shape.min(Direction.Axis.Y) >= 0) return null;
			return level.clipWithInteractionOverride(from, to, above, shape, state);
		}, ctx -> null);
		if (sunk == null) return hit;
		return hit.getType() == HitResult.Type.MISS
			|| from.distanceToSqr(sunk.getLocation()) < from.distanceToSqr(hit.getLocation()) ? sunk : hit;
	}
}
