package justfatlard.pandorical.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import justfatlard.pandorical.rules.Hats;
import net.minecraft.core.dispenser.DispenseBehavior;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.DispenserBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

/** A dispenser putting what may be worn on the head in front of it. A dropper overrides this and only drops. */
@Mixin(DispenserBlock.class)
public abstract class HatDispenserMixin {
	@ModifyReturnValue(method = "getDispenseMethods", at = @At("RETURN"))
	private List<DispenseBehavior> pandorical$hat(List<DispenseBehavior> behaviors, ServerLevel level, ItemStack stack) {
		return Hats.withHat(behaviors, stack, level);
	}
}
