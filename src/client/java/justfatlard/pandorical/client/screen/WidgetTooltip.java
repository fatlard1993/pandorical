package justfatlard.pandorical.client.screen;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.inventory.tooltip.BelowOrAboveWidgetTooltipPositioner;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.client.gui.screens.inventory.tooltip.MenuTooltipPositioner;
import net.minecraft.network.chat.Component;

/**
 * A tooltip for a drawn control, laid out as a vanilla button's is: wrapped to the vanilla width,
 * and kept off the control, beside the cursor when hovered and under or over it when focused.
 */
public final class WidgetTooltip {
    private WidgetTooltip() {}

    public static void show(GuiGraphicsExtractor graphics, Component text, int x, int y, int width, int height,
                            int mouseX, int mouseY, boolean focused) {
        Minecraft minecraft = Minecraft.getInstance();
        ScreenRectangle area = new ScreenRectangle(x, y, width, height);
        ClientTooltipPositioner positioner = focused
            ? new BelowOrAboveWidgetTooltipPositioner(area)
            : new MenuTooltipPositioner(area);
        graphics.setTooltipForNextFrame(minecraft.font, Tooltip.splitTooltip(minecraft, text), positioner,
            mouseX, mouseY, focused);
    }
}
