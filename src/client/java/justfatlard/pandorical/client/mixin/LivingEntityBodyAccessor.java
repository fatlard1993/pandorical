package justfatlard.pandorical.client.mixin;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.WalkAnimationState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/** A disguise's body shares its entity's walk and swing rather than copying their private counters. */
@Mixin(LivingEntity.class)
public interface LivingEntityBodyAccessor {
	@Mutable @Accessor("walkAnimation") void pandorical$setWalkAnimation(WalkAnimationState walk);

	@Accessor("swingState") LivingEntity.SwingState pandorical$swingState();

	@Mutable @Accessor("swingState") void pandorical$setSwingState(LivingEntity.SwingState swing);
}
