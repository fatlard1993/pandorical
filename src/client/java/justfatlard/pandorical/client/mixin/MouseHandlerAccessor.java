package justfatlard.pandorical.client.mixin;

import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The mouse button held down now, or null: the game keeps it and offers no way to ask. */
@Mixin(MouseHandler.class)
public interface MouseHandlerAccessor {
	@Accessor("activeButton")
	MouseButtonInfo pandorical$activeButton();
}
