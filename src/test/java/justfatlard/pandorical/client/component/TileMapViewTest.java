package justfatlard.pandorical.client.component;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Zooming keeps the block under the pointer there, stops at its ends, and settles on a whole step. */
class TileMapViewTest {
    private static void settle(TileMapView view) {
        for (int i = 0; i < 200; i++) view.ease(0.016);
    }

    @Test
    void theBlockUnderThePointerStaysThere() {
        TileMapView view = new TileMapView();
        view.reach(4);
        view.centre(1000, -500);
        double under = view.x + 120 / view.scale, down = view.z - 45 / view.scale;
        view.zoom(1, 120, -45);
        for (int i = 0; i < 60; i++) {
            view.ease(0.016);
            assertEquals(under, view.x + 120 / view.scale, 1e-6);
            assertEquals(down, view.z - 45 / view.scale, 1e-6);
        }
        settle(view);
        assertEquals(2, view.scale);
        view.zoom(-3, 120, -45);
        settle(view);
        assertEquals(0.25, view.scale);
        assertEquals(2, view.level(), "two halvings out wants the pictures two levels up");
        assertEquals(under, view.x + 120 / view.scale, 1e-6);
    }

    @Test
    void zoomStopsAtItsEnds() {
        TileMapView view = new TileMapView();
        view.reach(1);
        view.zoom(-5, 0, 0);
        assertFalse(view.canZoom(-1));
        assertEquals(1, view.level());
        view.zoom(9, 0, 0);
        assertFalse(view.canZoom(1));
        assertTrue(view.canZoom(-1));
        assertEquals(0, view.level());
    }

    @Test
    void draggingMovesTheLandWithTheHand() {
        TileMapView view = new TileMapView();
        view.reach(2);
        view.zoom(-1, 0, 0);
        settle(view);
        view.drag(10, -4);
        assertEquals(-20, view.x);
        assertEquals(8, view.z);
    }
}
