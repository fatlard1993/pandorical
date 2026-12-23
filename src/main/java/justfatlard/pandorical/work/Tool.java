package justfatlard.pandorical.work;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectUtil;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Breaking and placing the way a worker does, whether a program is running or a player is showing it
 * what to do: both go through here, so what is recorded is exactly what replays.
 */
public final class Tool {
	private Tool() {}

	/** A worker breaks as a copper pickaxe breaks: at its speed, and with drops only where it is the right tool. */
	private static final ItemStack PICKAXE = new ItemStack(Items.COPPER_PICKAXE);

	public static boolean canBreak(BlockState state, ServerLevel level, BlockPos pos) {
		return !state.isAir() && state.getDestroySpeed(level, pos) >= 0F;
	}

	/**
	 * What it breaks a block with: what it holds, an axe say, when that is better at the block than its own
	 * copper pickaxe, faster or getting drops the pickaxe would not, and the pickaxe otherwise.
	 */
	public static ItemStack using(BlockState state, ItemStack held) {
		if (held.isEmpty()) return PICKAXE;
		boolean better = held.getDestroySpeed(state) > PICKAXE.getDestroySpeed(state)
			|| state.requiresCorrectToolForDrops() && held.isCorrectToolForDrops(state) && !PICKAXE.isCorrectToolForDrops(state);
		return better ? held : PICKAXE;
	}

	/** How much of the block one tick of work breaks, out of 1: a player's formula, with the tool it breaks with. */
	public static float progressPerTick(ServerLevel level, BlockPos pos, BlockState state, ItemStack held) {
		float hardness = state.getDestroySpeed(level, pos);
		if (hardness == 0F) return 1F;
		ItemStack tool = using(state, held);
		return tool.getDestroySpeed(state) / hardness / (rightTool(state, tool) ? 30F : 100F);
	}

	/** What Haste makes of a body's work, a fifth more a level, as it does of a player's. */
	public static float haste(LivingEntity body) {
		return MobEffectUtil.hasDigSpeed(body) ? 1F + 0.2F * (MobEffectUtil.getDigSpeedAmplification(body) + 1) : 1F;
	}

	private static boolean rightTool(BlockState state, ItemStack tool) {
		return !state.requiresCorrectToolForDrops() || tool.isCorrectToolForDrops(state);
	}

	/**
	 * Breaks the block and returns what it drops, nothing where its tool is the wrong one. A held tool that
	 * did the breaking wears as a player's would, in the hand of {@code holder}.
	 */
	public static List<ItemStack> breakBlock(ServerLevel level, BlockPos pos, LivingEntity breaker, ItemStack held, LivingEntity holder) {
		BlockState state = level.getBlockState(pos);
		BlockEntity blockEntity = level.getBlockEntity(pos);
		ItemStack tool = using(state, held);
		float hardness = state.getDestroySpeed(level, pos);
		List<ItemStack> drops = rightTool(state, tool) ? Block.getDrops(state, level, pos, blockEntity, breaker, tool) : List.of();
		level.destroyBlockProgress(breaker.getId(), pos, -1);
		level.destroyBlock(pos, false, breaker);
		state.spawnAfterBreak(level, pos, tool, true, breaker);
		if (tool == held && hardness > 0F && held.isDamageableItem()) held.hurtAndBreak(1, holder, EquipmentSlot.MAINHAND);
		return drops;
	}

	/** Where a click on {@code hit} puts a block: into the clicked block if it can be replaced, else against it. */
	public static BlockPos placedAt(ServerLevel level, BlockHitResult hit, ItemStack held) {
		BlockPlaceContext context = new BlockPlaceContext(level, null, InteractionHand.MAIN_HAND, held, hit);
		return context.getClickedPos();
	}

	/** Places the block in {@code held} at {@code pos}, using one up. Not where {@code standing} is, unless nothing could stand in it. */
	public static boolean place(ServerLevel level, ItemStack held, BlockPos pos, AABB standing) {
		if (!(held.getItem() instanceof BlockItem block)) return false;
		if (standing.intersects(new AABB(pos)) && !block.getBlock().defaultBlockState().getCollisionShape(level, pos).isEmpty()) return false;
		BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
		BlockPlaceContext context = new BlockPlaceContext(level, null, InteractionHand.MAIN_HAND, held, hit);
		if (!context.replacingClickedOnBlock()) return false;
		return block.place(context).consumesAction();
	}
}
