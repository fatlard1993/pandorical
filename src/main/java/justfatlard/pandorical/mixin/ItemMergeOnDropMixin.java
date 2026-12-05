package justfatlard.pandorical.mixin;

import justfatlard.pandorical.drops.DropsPolicy;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A dropped stack, once in the world, looks round for stacks to merge with straight away. See DropsPolicy. */
@Mixin(ServerLevel.class)
public abstract class ItemMergeOnDropMixin {

	@Inject(method = "addFreshEntity", at = @At("RETURN"))
	private void pandorical$mergeOnDrop(Entity entity, CallbackInfoReturnable<Boolean> cir) {
		if (!cir.getReturnValueZ() || !(entity instanceof ItemEntity item) || item.isRemoved()) return;
		if (!DropsPolicy.mergeOnDrop(((ServerLevel) (Object) this).getServer())) return;
		((ItemEntityAccessor) item).pandorical$mergeWithNeighbours();
	}
}
