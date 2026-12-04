package justfatlard.pandorical.work;

import justfatlard.pandorical.api.Worker;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * What a worker's body can reach and see. Everything a program asks of a worker goes through here,
 * so nothing it asks is anything the body could not do on its own.
 */
public final class Reach {
	private Reach() {}

	/** How far round a block a body can work it: a block across, and down from the third row. */
	private static final double REACH_ACROSS = 1.0;
	private static final double REACH_UP = 1.5;

	public static boolean inReach(ServerLevel level, BlockPos pos, BlockState state, AABB body) {
		VoxelShape collision = state.getCollisionShape(level, pos);
		// The whole block, and its shape where that reaches out of it (a fence's height): a thin one, a shut gate or a
		// door, is reached from the block beside it however far into that block the body stopped.
		AABB shape = collision.isEmpty() ? new AABB(0, 0, 0, 1, 1, 1) : collision.bounds().minmax(new AABB(0, 0, 0, 1, 1, 1));
		AABB reach = new AABB(shape.minX - REACH_ACROSS, shape.minY - REACH_UP, shape.minZ - REACH_ACROSS,
			shape.maxX + REACH_ACROSS, shape.maxY + 0.5, shape.maxZ + REACH_ACROSS).move(pos);
		return reach.intersects(body);
	}

	/**
	 * Whether the body's eyes see the block: it does not work one through a wall or floor. Aimed at
	 * the block's own outline, so a lever or a button is looked at where it is, not where a full block
	 * would be. A spot with nothing in it, where a block is to be placed, is seen when nothing stands
	 * between the body and it.
	 */
	public static boolean seesAnySide(ServerLevel level, LivingEntity body, BlockPos pos) {
		Vec3 eyes = body.getEyePosition();
		VoxelShape outline = level.getBlockState(pos).getShape(level, pos);
		if (outline.isEmpty()) {
			HitResult hit = level.clip(new ClipContext(eyes, Vec3.atCenterOf(pos), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, body));
			return hit.getType() == HitResult.Type.MISS || ((BlockHitResult) hit).getBlockPos().equals(pos);
		}
		AABB box = outline.bounds().move(pos);
		Vec3 center = box.getCenter();
		for (Direction side : Direction.values()) {
			Vec3 face = center.add(side.getStepX() * box.getXsize() / 2, side.getStepY() * box.getYsize() / 2, side.getStepZ() * box.getZsize() / 2);
			HitResult hit = level.clip(new ClipContext(eyes, face, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, body));
			if (hit.getType() == HitResult.Type.BLOCK && ((BlockHitResult) hit).getBlockPos().equals(pos)) return true;
		}
		return false;
	}

	public static boolean canWork(ServerLevel level, LivingEntity body, BlockPos pos, BlockState state) {
		return inReach(level, pos, state, body.getBoundingBox()) && seesAnySide(level, body, pos);
	}

	/** Whether a walk takes the worker to where the block is in reach. */
	public static boolean canGetTo(ServerLevel level, Worker worker, BlockPos pos, BlockState state) {
		LivingEntity body = worker.body();
		if (inReach(level, pos, state, body.getBoundingBox())) return true;
		@Nullable BlockPos end = worker.pathEnd(pos);
		if (end == null) return false;
		Vec3 feet = Vec3.atBottomCenterOf(end);
		return inReach(level, pos, state, body.getBoundingBox().move(feet.subtract(body.position())));
	}

	/** Puts {@code stack} in the worker's hand, as far as it goes with what is already there; returns what is left. */
	public static ItemStack intoHand(Worker worker, ItemStack stack) {
		ItemStack held = worker.body().getMainHandItem();
		if (held.isEmpty()) {
			worker.hold(stack);
			return ItemStack.EMPTY;
		}
		if (!ItemStack.isSameItemSameComponents(held, stack)) return stack;
		int moved = Math.min(stack.getCount(), held.getMaxStackSize() - held.getCount());
		held.grow(moved);
		stack.shrink(moved);
		return stack;
	}

	/**
	 * Throws {@code stack} from {@code thrower}'s hand to land on {@code toward}: an arc worked out from the
	 * distance, where the drop key's fixed push would fall short of anything past arm's length. Whoever
	 * threw it waits the usual moment before it can be picked up again, so a worker does not catch its own.
	 */
	public static void toss(ServerLevel level, LivingEntity thrower, ItemStack stack, BlockPos toward) {
		if (stack.isEmpty()) return;
		Vec3 from = new Vec3(thrower.getX(), thrower.getEyeY() - 0.3, thrower.getZ());
		Vec3 to = Vec3.atCenterOf(toward).add(0, 0.5, 0);
		double dx = to.x - from.x, dy = to.y - from.y, dz = to.z - from.z;
		double across = Math.sqrt(dx * dx + dz * dz);
		double ticks = Math.max(8, across * 3);
		// Items lose about a tenth of their way to drag over a short flight, and fall 0.04 a tick each tick.
		double reach = 1 / (ticks * 0.9);
		ItemEntity item = new ItemEntity(level, from.x, from.y, from.z, stack.copy(),
			dx * reach, (dy + 0.02 * ticks * ticks) / ticks, dz * reach);
		item.setThrower(thrower);
		item.setDefaultPickUpDelay();
		level.addFreshEntity(item);
	}
}
