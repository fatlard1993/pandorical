package justfatlard.pandorical.mixin;

import net.minecraft.world.entity.decoration.Mannequin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** The mannequin's "NPC" line under its name, which an NPC with a name of its own does without. */
@Mixin(Mannequin.class)
public interface MannequinAccess {
	@Invoker("setHideDescription")
	void pandorical$setHideDescription(boolean hide);
}
