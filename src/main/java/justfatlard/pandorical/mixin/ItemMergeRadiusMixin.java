package justfatlard.pandorical.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import justfatlard.pandorical.drops.DropsPolicy;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Dropped stacks merge from further apart, but never through a block. See DropsPolicy. */
@Mixin(ItemEntity.class)
public abstract class ItemMergeRadiusMixin {

	/** Widens vanilla's box rather than replacing the search, which Lithium redirects. */
	@ModifyExpressionValue(method = "mergeWithNeighbours", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/phys/AABB;inflate(DDD)Lnet/minecraft/world/phys/AABB;"))
	private AABB pandorical$widerReach(AABB reach) {
		ItemEntity self = (ItemEntity) (Object) this;
		if (!(self.level() instanceof ServerLevel level)) return reach;
		if (DropsPolicy.mergesAsVanilla(level.getServer(), self.getItem())) return reach;
		int tenths = DropsPolicy.mergeRadius(level.getServer());
		double across = Math.max(0, tenths - DropsPolicy.VANILLA_MERGE_TENTHS) / 10.0;
		double up = DropsPolicy.verticalTenths(level.getServer()) / 10.0;
		return across == 0 && up == 0 ? reach : reach.inflate(across, up, across);
	}

	/** An item tagged never to merge looks for nothing to merge with. */
	@Inject(method = "mergeWithNeighbours", at = @At("HEAD"), cancellable = true)
	private void pandorical$neverMerge(CallbackInfo ci) {
		ItemEntity self = (ItemEntity) (Object) this;
		if (self.level() instanceof ServerLevel level && DropsPolicy.neverMerges(level.getServer(), self.getItem())) ci.cancel();
	}

	@Inject(method = "tryToMerge", at = @At("HEAD"), cancellable = true)
	private void pandorical$notThroughBlocks(ItemEntity other, CallbackInfo ci) {
		ItemEntity self = (ItemEntity) (Object) this;
		if (!(self.level() instanceof ServerLevel level)) return;
		// Another stack reaching for one tagged never to merge, at any reach.
		if (DropsPolicy.neverMerges(level.getServer(), other.getItem())) {
			ci.cancel();
			return;
		}
		if (!DropsPolicy.widerMerge(level.getServer())) return;
		if (!ItemEntity.areMergable(self.getItem(), other.getItem())) return;
		Vec3 from = self.getBoundingBox().getCenter();
		Vec3 to = other.getBoundingBox().getCenter();
		// Both in one open cell, as two stacks on the same floor mostly are: nothing can stand between.
		CollisionContext context = CollisionContext.of(self);
		BlockPos cell = BlockPos.containing(from);
		if (cell.equals(BlockPos.containing(to)) && level.getBlockState(cell).getCollisionShape(level, cell, context).isEmpty()) return;
		ClipContext between = new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, context);
		if (level.clip(between).getType() != HitResult.Type.MISS) ci.cancel();
	}
}
