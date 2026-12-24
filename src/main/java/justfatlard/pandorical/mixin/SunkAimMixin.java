package justfatlard.pandorical.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import justfatlard.pandorical.shape.SunkAim;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** On both sides: the client aims with this, and the server asks it what a player is looking at. */
@Mixin(Entity.class)
public abstract class SunkAimMixin {
	@WrapOperation(method = "pick", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/level/Level;clip(Lnet/minecraft/world/level/ClipContext;)Lnet/minecraft/world/phys/BlockHitResult;"))
	private BlockHitResult pandorical$hitSunk(Level level, ClipContext look, Operation<BlockHitResult> original) {
		return SunkAim.nearest(level, CollisionContext.of((Entity) (Object) this), look.getFrom(), look.getTo(), original.call(level, look));
	}
}
