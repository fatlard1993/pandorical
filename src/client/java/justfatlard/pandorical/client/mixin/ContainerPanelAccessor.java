package justfatlard.pandorical.client.mixin;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(AbstractContainerScreen.class)
public interface ContainerPanelAccessor {
    @Accessor("leftPos")
    int pandorical$leftPos();

    @Accessor("topPos")
    int pandorical$topPos();
}
