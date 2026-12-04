package justfatlard.pandorical.mixin;

import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** How long before an item on the ground may be picked up: just dropped, or never. */
@Mixin(ItemEntity.class)
public interface ItemEntityAccessor {
	@Accessor("pickupDelay")
	int pandorical$pickupDelay();
}
