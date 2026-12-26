package justfatlard.pandorical.landing;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import justfatlard.pandorical.Pandorical;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.vehicle.VehicleEntity;
import net.minecraft.world.level.block.CrackingIceBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Getting whoever many blocks were just put down on out of them: see {@link justfatlard.pandorical.api.LandingApi#makeRoom}. */
final class Room {
	private Room() {}

	private static final int STEP_OUT = 24;
	private static final int STEP_UP = 4;
	/** A step up or down counts for this many across, so nobody is put on a roof with the ground beside them. */
	private static final int CLIMB = 4;
	/** Resting against a block, or a shade into one, is not being in it. */
	private static final double TOUCHING = 0.01;

	private static final List<BlockPos> NEAREST = nearest();

	static void around(ServerLevel level, AABB within, Predicate<Entity> leave, Runnable change) {
		Map<Entity, Boolean> free = new LinkedHashMap<>();
		Set<Entity> seen = new HashSet<>();
		for (LivingEntity living : level.getEntitiesOfClass(LivingEntity.class, within.inflate(1), LivingEntity::isAlive)) {
			Entity whole = living.getRootVehicle();
			if (!seen.add(whole) || leave.test(living) || leave.test(whole)) continue;
			// Another mod's vehicle may be its own seat of a bigger thing, and is not ours to pick up.
			if (!(whole instanceof LivingEntity || whole instanceof VehicleEntity) || whole.noPhysics || whole.isSpectator()) continue;
			if (!stuck(level, whole, Vec3.ZERO)) free.put(whole, level.containsAnyLiquid(whole.getBoundingBox()));
		}
		try {
			change.run();
		} finally {
			free.forEach((entity, swimming) -> {
				try {
					if (!entity.isRemoved() && stuck(level, entity, Vec3.ZERO)) stepOut(level, entity, swimming);
				} catch (RuntimeException e) {
					Pandorical.LOGGER.error("Could not step {} out of what was put down on it", entity, e);
				}
			});
		}
	}

	private static boolean stuck(ServerLevel level, Entity entity, Vec3 moved) {
		if (!level.noBlockCollision(entity, entity.getBoundingBox().move(moved).deflate(TOUCHING))) return true;
		for (Entity rider : entity.getPassengers()) if (stuck(level, rider, moved)) return true;
		return false;
	}

	private static void stepOut(ServerLevel level, Entity entity, boolean swimming) {
		BlockPos from = entity.blockPosition();
		for (BlockPos step : NEAREST) {
			BlockPos to = from.offset(step);
			if (!level.hasChunkAt(to) || level.isOutsideBuildHeight(to) || !holds(level, to, swimming)) continue;
			Vec3 at = Vec3.atBottomCenterOf(to);
			if (stuck(level, entity, at.subtract(entity.position()))) continue;
			entity.teleportTo(at.x, at.y, at.z);
			entity.resetFallDistance();
			return;
		}
	}

	private static boolean holds(ServerLevel level, BlockPos feet, boolean swimming) {
		if (level.getFluidState(feet).is(FluidTags.WATER)) return swimming && !level.getFluidState(feet.above()).is(FluidTags.LAVA);
		if (Landings.burnsOrDrowns(level, feet) || Landings.burnsOrDrowns(level, feet.above())) return false;
		BlockPos floor = feet.below();
		BlockState under = level.getBlockState(floor);
		return !under.getCollisionShape(level, floor).isEmpty() && !(under.getBlock() instanceof CrackingIceBlock) && !under.is(BlockTags.CAMPFIRES);
	}

	private static List<BlockPos> nearest() {
		List<BlockPos> steps = new ArrayList<>();
		for (BlockPos step : BlockPos.betweenClosed(-STEP_OUT, -STEP_UP, -STEP_OUT, STEP_OUT, STEP_UP, STEP_OUT)) steps.add(step.immutable());
		steps.sort(Comparator.comparingInt(step -> step.getX() * step.getX() + step.getZ() * step.getZ()
			+ step.getY() * step.getY() * CLIMB * CLIMB));
		return List.copyOf(steps);
	}
}
