package justfatlard.pandorical.mixin;

import justfatlard.pandorical.MountPolicy;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.happyghast.HappyGhast;
import net.minecraft.world.entity.animal.nautilus.AbstractNautilus;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * {@link HorseSteeringMixin} for the mounts that swim and fly. The rider's look still takes them up
 * and down, since they have no other way down.
 */
@Mixin({AbstractNautilus.class, HappyGhast.class})
public abstract class FlyerSteeringMixin {

	/** Each creature's own {@code tickRidden} takes this much of the turn it is asked for in a tick. */
	private static final float NAUTILUS_TAKES = 0.5F;
	private static final float GHAST_TAKES = 0.08F;

	/** Degrees a tick at full lock: a nautilus answers like a horse, a ghast comes about like a boat. */
	private static final float NAUTILUS_TURN = 10.0F;
	private static final float GHAST_TURN = 4.0F;

	@Inject(method = "getRiddenRotation", at = @At("RETURN"), cancellable = true)
	private void pandorical$steerLikeABoat(LivingEntity rider, CallbackInfoReturnable<Vec2> cir) {
		if (!MountPolicy.freeLook()) return;

		LivingEntity mount = (LivingEntity) (Object) this;
		float asked = mount instanceof HappyGhast ? GHAST_TURN / GHAST_TAKES : NAUTILUS_TURN / NAUTILUS_TAKES;
		float turn = rider instanceof Player player ? player.xxa : 0.0F;
		cir.setReturnValue(new Vec2(cir.getReturnValue().x, mount.getYRot() - turn * asked));
	}

	@Inject(method = "getRiddenInput", at = @At("RETURN"), cancellable = true)
	private void pandorical$noStrafing(Player rider, Vec3 input, CallbackInfoReturnable<Vec3> cir) {
		if (!MountPolicy.freeLook()) return;

		Vec3 moved = cir.getReturnValue();
		cir.setReturnValue(new Vec3(0.0, moved.y, moved.z));
	}
}
