package justfatlard.pandorical.client.component;

import justfatlard.pandorical.protocol.ComponentDef;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.Map;

/**
 * Clips its children to its bounds and scrolls them by whole items. The scroll is client-side
 * drawing only: children keep their built positions and ScreenHelper draws them shifted.
 */
public class ScrollPanelComponent extends AbstractComponent {
    private int scrollOffset;
    private int scrollStep;
    private int itemHeight;
    private int visibleItems;
    private int totalItems;
    private boolean showScrollbar;
    private int bgColor;

    private static final int SCROLLBAR_WIDTH = 6;
    private static final int MIN_THUMB_HEIGHT = 10;

    @Override
    public void init(ComponentDef def, ComponentContext context) {
        super.init(def, context);
        parseStyle();
    }

    @Override
    public void updateProps(Map<String, String> changedProps) {
        super.updateProps(changedProps);
        parseStyle();
    }

    @Override
    public void carryOverFrom(PandoricalComponent previous) {
        super.carryOverFrom(previous);
        ScrollPanelComponent old = (ScrollPanelComponent) previous;
        scrollOffset = Math.clamp(old.scrollOffset, 0, Math.max(0, totalItems - visibleItems));
    }

    private void parseStyle() {
        scrollOffset = parseInt("scroll_offset", 0);
        scrollStep = Math.max(1, parseInt("scroll_step", 1));
        itemHeight = parseInt("item_height", 22);
        visibleItems = parseInt("visible_items", 5);
        totalItems = parseInt("total_items", 0);
        showScrollbar = parseBool("show_scrollbar", true);
        bgColor = parseColor("background", 0x00000000);
    }

    @Override
    public void render(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        if ((bgColor & 0xFF000000) != 0) {
            graphics.fill(x, y, x + width, y + height, bgColor);
        }

        if (showScrollbar && totalItems > visibleItems) {
            int scrollbarX = x + width - SCROLLBAR_WIDTH;
            int thumbHeight = Math.max(MIN_THUMB_HEIGHT, (int) ((float) visibleItems / totalItems * height));
            int maxScroll = totalItems - visibleItems;
            int thumbY = maxScroll > 0 ? y + (int) ((float) scrollOffset / maxScroll * (height - thumbHeight)) : y;

            graphics.fill(scrollbarX, y, scrollbarX + SCROLLBAR_WIDTH, y + height, 0xFF333333);
            graphics.fill(scrollbarX + 1, thumbY, scrollbarX + SCROLLBAR_WIDTH - 1, thumbY + thumbHeight, 0xFFAAAAAA);
        }
    }

    public int scrollPixels() {
        return scrollOffset * itemHeight;
    }

    public int[] getClipBounds() {
        return new int[]{ x, y, x + width, y + height };
    }

    /** Wheel travel not yet spent on a whole item: touchpads send runs of small fractions. */
    private double pending;

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        if (!isMouseOver(mouseX, mouseY) || totalItems <= visibleItems) return false;
        pending -= amount * scrollStep;
        int steps = (int) pending;
        if (steps == 0) return true;
        pending -= steps;
        scrollTo(scrollOffset + steps);
        return true;
    }

    /**
     * Scrolls the least that brings a child spanning {@code top} to {@code bottom}, in built
     * positions, inside the panel: for keyboard focus moving onto one scrolled out of view.
     */
    public void reveal(int top, int bottom) {
        if (itemHeight <= 0) return;
        int shift = scrollPixels();
        if (top - shift < y) {
            scrollTo(Math.floorDiv(top - y, itemHeight));
        } else if (bottom - shift > y + height) {
            scrollTo(Math.ceilDiv(bottom - y - height, itemHeight));
        }
    }

    private void scrollTo(int offset) {
        int newOffset = Math.clamp(offset, 0, Math.max(0, totalItems - visibleItems));
        if (newOffset == scrollOffset) return;
        scrollOffset = newOffset;
        if (context != null && context.sendAction() != null) {
            context.sendAction().accept(id, Map.of(
                "scroll_offset", String.valueOf(scrollOffset)
            ));
        }
    }
}
