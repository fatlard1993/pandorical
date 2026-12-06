package justfatlard.pandorical.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** A program's attack swings a stand-in player that never ticks: its swing is charged by hand. */
@Mixin(LivingEntity.class)
public interface AttackChargeAccessor {
	@Accessor("attackStrengthTicker")
	void pandorical$setAttackStrengthTicker(int ticks);
}
