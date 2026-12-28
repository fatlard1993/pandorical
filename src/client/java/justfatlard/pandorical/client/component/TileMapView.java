package justfatlard.pandorical.client.component;

/**
 * Where a tile map is looking: the block at its middle and how large a block is drawn. Each step of
 * zoom doubles or halves a block, so a picture's pixels always land on whole ones, and the drawn size
 * eases from one step to the next about the point that was zoomed on.
 */
final class TileMapView {
    /** Four interface pixels a block. */
    static final int CLOSEST = 2;
    private static final double WORLD_EDGE = 30_000_000;
    /** How much of the way to the asked-for size is left after a second. */
    private static final double EASE_LEFT = 1e-6;

    double x, z;
    /** Interface pixels a block, as drawn now. */
    double scale = 1;
    int step;
    private int furthest;
    /** The point being zoomed on, from the map's middle, in interface pixels. */
    private double aboutX, aboutY;

    void reach(int levels) {
        furthest = -levels;
        if (step < furthest) step = furthest;
    }

    double target() {
        return Math.pow(2, step);
    }

    /** The level whose pictures are wanted: drawn a pixel to a pixel, or larger once closer than that. */
    int level() {
        return Math.max(0, -step);
    }

    boolean canZoom(int by) {
        return step + by >= furthest && step + by <= CLOSEST;
    }

    void zoom(int by, double aboutX, double aboutY) {
        step = Math.clamp(step + by, furthest, CLOSEST);
        this.aboutX = aboutX;
        this.aboutY = aboutY;
    }

    void ease(double seconds) {
        double target = target();
        if (scale == target) return;
        double left = Math.pow(EASE_LEFT, Math.min(seconds, 1));
        double next = target * Math.pow(scale / target, left);
        if (Math.abs(next / target - 1) < 0.004) next = target;
        // The block under the point zoomed on stays under it
        x += aboutX / scale - aboutX / next;
        z += aboutY / scale - aboutY / next;
        scale = next;
        clamp();
    }

    /** Slides what is under the hand by this many interface pixels. */
    void drag(double dx, double dy) {
        x -= dx / scale;
        z -= dy / scale;
        clamp();
    }

    void centre(double x, double z) {
        this.x = x;
        this.z = z;
        clamp();
    }

    private void clamp() {
        x = Math.clamp(x, -WORLD_EDGE, WORLD_EDGE);
        z = Math.clamp(z, -WORLD_EDGE, WORLD_EDGE);
    }

    void copy(TileMapView other) {
        x = other.x;
        z = other.z;
        step = Math.clamp(other.step, furthest, CLOSEST);
        scale = target();
    }
}
