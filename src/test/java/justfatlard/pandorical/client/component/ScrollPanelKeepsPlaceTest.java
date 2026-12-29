package justfatlard.pandorical.client.component;

import justfatlard.pandorical.api.ComponentBuilder;
import justfatlard.pandorical.api.ComponentType;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** A list a player has scrolled stays where they left it when the server changes something else about it. */
class ScrollPanelKeepsPlaceTest {
    private static final int ROW = 10;

    private static ScrollPanelComponent scrolledTo(int rows) {
        ScrollPanelComponent panel = new ScrollPanelComponent();
        panel.init(new ComponentBuilder("list", ComponentType.SCROLL_PANEL).bounds(0, 0, 100, 50)
                .prop(ComponentType.PROP_ITEM_HEIGHT, ROW).prop(ComponentType.PROP_VISIBLE_ITEMS, 5)
                .prop(ComponentType.PROP_TOTAL_ITEMS, 20).prop(ComponentType.PROP_SCROLL_OFFSET, 0).build(),
            new ComponentContext("screen", "test:type", 0, 0, null, (id, data) -> {}, null));
        panel.mouseScrolled(10, 10, -rows);
        assertEquals(rows * ROW, panel.scrollPixels(), "the wheel itself");
        return panel;
    }

    @Test
    void aChangeToSomethingElseLeavesItWhereItIs() {
        ScrollPanelComponent panel = scrolledTo(4);
        panel.updateProps(Map.of(ComponentType.PROP_BACKGROUND, "#FF000000"));
        assertEquals(4 * ROW, panel.scrollPixels());
    }

    @Test
    void theServerCanStillScrollIt() {
        ScrollPanelComponent panel = scrolledTo(4);
        panel.updateProps(Map.of(ComponentType.PROP_SCROLL_OFFSET, "1"));
        assertEquals(ROW, panel.scrollPixels());
    }

    @Test
    void aListGrownShorterIsNotLeftPastItsEnd() {
        ScrollPanelComponent panel = scrolledTo(12);
        panel.updateProps(Map.of(ComponentType.PROP_TOTAL_ITEMS, "8"));
        assertEquals(3 * ROW, panel.scrollPixels());
    }
}
