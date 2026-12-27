package justfatlard.pandorical.client.body;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;

/**
 * One limp body: a box of points held rigid, dropped on the world's blocks, with limbs that hang and
 * lag as it turns, and bend rather than go into the ground. Arithmetic only, twenty steps a second;
 * nothing here knows the game, so it is tested without one.
 *
 * <p>Two frames. The body's own has its feet at -y, its head at +y and its face to -z. A limb's turn is
 * in the model's, which is that frame with x and y reversed, as the game draws models.
 */
public final class Ragdoll {

    /** The world's solid blocks. */
    public interface Ground {
        /** Moves {@code to} back out of anything solid between the two and says whether it had to. */
        boolean stop(Vector3d from, Vector3d to);

        /** How far under the top of the ground a place is: 0 in the open, {@link #NO_TOP} with no top near. */
        double depth(double x, double y, double z);
    }

    /** Deeper than this is inside a wall, and up is no way out of it. */
    public static final double WALL = 0.6;
    public static final double NO_TOP = 2.5;

    /** How a limb hangs: down from its joint, or a head, up from it. */
    public enum Kind { LIMB, HEAD }

    /** Turns to add to a limb's own, in radians. */
    public static final class Limb {
        final Kind kind;
        final float splayX, splayZ;
        float x, z, wasX, wasZ;
        private float speedX, speedZ;
        BodyShape.Joint joint;

        Limb(Kind kind, float splayX, float splayZ) {
            this.kind = kind;
            this.splayX = splayX;
            this.splayZ = splayZ;
        }

        public float x(float partial) { return wasX + (x - wasX) * partial; }
        public float z(float partial) { return wasZ + (z - wasZ) * partial; }

        float reach() { return kind == Kind.HEAD ? 0.5F : 1.3F; }
    }

    /** Where the body lies in the end: its middle and its turn. */
    public record Rest(Vector3d middle, Quaternionf turn) {}

    private static final int STEPS = 4;
    private static final int HOLDS = 5;
    private static final double GRAVITY = 0.08;
    /** A body still moving after this is stopped: one jammed in a corner can shiver for ever. */
    static final int LONGEST = 70;
    static final int SHORTEST = 14;
    static final int SETTLING = 10;
    static final int LYING = 12;
    static final int FADING = 14;

    private enum Phase { FALLING, SETTLING, LYING, FADING, DONE }

    /** A corner this far in the ground is on it. */
    private static final double SLACK = 0.03;
    private static final float BEND = 0.16F;

    /** Eight corners, and four more halfway along: a body across a step lies on it. */
    private static final int POINTS = 12;

    private final Vector3d[] at = new Vector3d[POINTS];
    private final Vector3d[] speed = new Vector3d[POINTS];
    private final Vector3d[] old = new Vector3d[POINTS];
    private final double[][] apart = new double[POINTS][POINTS];
    private final BodyShape shape;
    private final Vector3f shapeMiddle;
    /** What is still in the ground once the limbs have bent is lifted out of it. */
    private double lift, wasLift;
    private final Map<String, Limb> limbs = new HashMap<>();
    private final Random random;
    private final Rest rest;

    private final Vector3d middle = new Vector3d(), wasMiddle = new Vector3d();
    private final Quaternionf turn = new Quaternionf(), wasTurn = new Quaternionf();
    private final Vector3d speedNow = new Vector3d();
    private final Vector3d settleFrom = new Vector3d();
    private final Quaternionf settleTurn = new Quaternionf();
    private Phase phase = Phase.FALLING;
    private int age, inPhase, still;
    private boolean touching;

    /**
     * @param feet  where it stands as it dies
     * @param turn  how it stands, its own frame to the world's
     * @param push  blocks a tick
     * @param rest  null for one that fades where it lands
     */
    public Ragdoll(Vector3d feet, Quaternionf turn, BodyShape shape, Vector3d push, Rest rest, long seed) {
        this.random = new Random(seed);
        this.rest = rest;
        this.turn.set(turn);
        this.shape = shape;
        this.shapeMiddle = shape.middle();
        Vector3f size = shape.max().sub(shape.min(), new Vector3f());
        this.middle.set(feet).add(turn.transform(new Vector3d(shapeMiddle)));
        for (int i = 0; i < POINTS; i++) {
            boolean halfway = i >= 8, top = !halfway && (i & 2) != 0, foot = !halfway && !top, back = halfway ? (i & 2) != 0 : (i & 4) != 0;
            double depth = top ? shape.topDepth() : size.z;
            double width = foot ? shape.footWidth() : size.x;
            Vector3d corner = new Vector3d((i & 1) == 0 ? -width / 2 : width / 2,
                halfway ? 0 : top ? size.y / 2 : -size.y / 2, back ? depth / 2 : -depth / 2);
            at[i] = turn.transform(corner).add(middle);
            old[i] = new Vector3d(at[i]);
        }
        for (int i = 0; i < POINTS; i++) for (int j = 0; j < POINTS; j++) apart[i][j] = at[i].distance(at[j]);

        // Over the way it was pushed, or backwards when it only dropped; and never quite straight.
        Vector3d way = new Vector3d(push.x, 0, push.z);
        double hard = way.length();
        if (hard < 0.03) turn.transform(way.set((random.nextDouble() - 0.5) * 0.8, 0, 1)).normalize();
        else way.normalize();
        if (size.z > size.x * 1.2F) {
            // What is longer than it is wide goes over on its side, whichever way it is pushed.
            Vector3d side = turn.transform(new Vector3d(1, 0, 0));
            double lean = side.dot(way);
            way.set(side).mul(Math.abs(lean) < 0.1 ? (random.nextBoolean() ? 1 : -1) : Math.signum(lean));
        }
        double over = (0.075 + Math.min(hard, 0.7) * 0.16) * 1.8 / Math.max(1.0, size.y);
        // And never so gently that it rocks back onto its feet: enough to carry its middle over their edge.
        Vector3d own = turn.conjugate(new Quaternionf()).transform(new Vector3d(way));
        double edge = Math.abs(own.x) * shape.footWidth() / 2 + Math.abs(own.z) * size.z / 2, high = size.y / 2;
        double corner = edge * edge + high * high;
        double least = 1.5 * Math.sqrt(1.5 * GRAVITY * (Math.sqrt(corner) - high) / corner);
        Vector3d shove = new Vector3d(push);
        if (over < least || size.z > size.x * 1.2F) {
            over = Math.max(over, least);
            // About the edge it goes over, and not about its middle, which only stamps its feet.
            shove.fma(Math.max(0, least * high - push.dot(way)), way);
            shove.y = Math.max(shove.y, least * edge);
        }
        Vector3d spin = new Vector3d(way.z, 0, -way.x).mul(over).add(0, (random.nextDouble() - 0.5) * 0.12, 0);
        for (int i = 0; i < POINTS; i++) {
            Vector3d arm = new Vector3d(at[i]).sub(middle);
            speed[i] = spin.cross(arm, new Vector3d()).add(shove);
        }
        shape.joints().keySet().stream().sorted().forEach(name -> limb(name, name.endsWith("/head") ? Kind.HEAD : Kind.LIMB));
        remember();
    }

    public Limb limb(String name, Kind kind) {
        return limbs.computeIfAbsent(name, key -> {
            Limb limb = kind == Kind.HEAD ? new Limb(kind, 0F, spread(0.3F)) : new Limb(kind, spread(0.35F), spread(0.5F));
            limb.joint = shape.joints().get(key);
            return limb;
        });
    }

    private float spread(float most) {
        return (random.nextFloat() * 2F - 1F) * most;
    }

    public void tick(Ground ground, boolean wet) {
        remember();
        age++;
        inPhase++;
        switch (phase) {
            case FALLING -> {
                fall(ground, wet);
                keepOut(ground, 1);
                boolean slow = speedNow.length() < 0.02 && touching;
                still = slow ? still + 1 : 0;
                if (age >= SHORTEST && still >= 5 || age >= LONGEST) {
                    settleFrom.set(middle);
                    settleTurn.set(turn);
                    go(rest == null ? Phase.LYING : Phase.SETTLING);
                }
            }
            case SETTLING -> {
                float along = Math.min(1F, inPhase / (float) SETTLING);
                along = along * along * (3F - 2F * along);
                settleFrom.lerp(rest.middle(), along, middle);
                settleTurn.slerp(rest.turn(), along, turn);
                for (Limb limb : limbs.values()) {
                    limb.x *= 1F - along;
                    limb.z *= 1F - along;
                }
                keepOut(ground, 1 - Math.pow(along, 4));
                if (inPhase >= SETTLING) go(Phase.DONE);
            }
            case LYING -> {
                keepOut(ground, 1);
                if (inPhase >= LYING) go(Phase.FADING);
            }
            case FADING -> { if (inPhase >= FADING) go(Phase.DONE); }
            case DONE -> { }
        }
    }

    private void go(Phase next) {
        phase = next;
        inPhase = 0;
    }

    private void remember() {
        wasMiddle.set(middle);
        wasTurn.set(turn);
        wasLift = lift;
        for (Limb limb : limbs.values()) {
            limb.wasX = limb.x;
            limb.wasZ = limb.z;
        }
    }

    private void fall(Ground ground, boolean wet) {
        Vector3d speedBefore = new Vector3d(speedNow);
        touching = false;
        double step = 1.0 / STEPS;
        for (int s = 0; s < STEPS; s++) {
            boolean[] hit = new boolean[POINTS];
            for (int i = 0; i < POINTS; i++) {
                old[i].set(at[i]);
                speed[i].y -= (wet ? GRAVITY * 0.15 : GRAVITY) * step;
                speed[i].mul(wet ? 0.95 : 0.995);
                if (rest != null) drawHome(speed[i], step);
                at[i].fma(step, speed[i]);
            }
            for (int h = 0; h < HOLDS; h++) {
                for (int i = 0; i < POINTS; i++) for (int j = i + 1; j < POINTS; j++) hold(i, j);
                for (int i = 0; i < POINTS; i++) hit[i] |= ground.stop(old[i], at[i]);
            }
            for (int i = 0; i < POINTS; i++) {
                at[i].sub(old[i], speed[i]).div(step);
                if (hit[i]) {
                    speed[i].mul(0.72);
                    touching = true;
                }
            }
        }
        measure();
        middle.sub(wasMiddle, speedNow);
        swing(new Vector3d(speedNow).sub(speedBefore));
    }

    /** A body that ends as a figure does not stray far from where the figure will be. */
    private void drawHome(Vector3d speed, double step) {
        double dx = rest.middle().x - middle.x, dz = rest.middle().z - middle.z;
        double far = Math.sqrt(dx * dx + dz * dz);
        if (far < 0.7) return;
        double pull = 0.07 * Math.min(1.5, far - 0.7) * step / far;
        speed.add(dx * pull, 0, dz * pull);
    }

    private void hold(int i, int j) {
        double dx = at[j].x - at[i].x, dy = at[j].y - at[i].y, dz = at[j].z - at[i].z;
        double now = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (now < 1.0E-6) return;
        double give = (now - apart[i][j]) / now / 2;
        at[i].add(dx * give, dy * give, dz * give);
        at[j].sub(dx * give, dy * give, dz * give);
    }

    /** The middle and turn of the box as its corners now stand. */
    private void measure() {
        middle.zero();
        Vector3d right = new Vector3d(), up = new Vector3d(), back = new Vector3d();
        for (int i = 0; i < 8; i++) {
            middle.add(at[i]);
            if ((i & 1) == 0) right.sub(at[i]); else right.add(at[i]);
            if ((i & 2) == 0) up.sub(at[i]); else up.add(at[i]);
            if ((i & 4) == 0) back.sub(at[i]); else back.add(at[i]);
        }
        middle.div(8);
        up.normalize();
        right.fma(-right.dot(up), up).normalize();
        right.cross(up, back).normalize();
        turn.setFromNormalized(new org.joml.Matrix3d(right, up, back)).normalize();
    }

    private void swing(Vector3d jolt) {
        // What a limb feels: gravity while the body is in the air, and less any jolt the body took.
        Vector3f felt = new Vector3f((float) -jolt.x, (float) ((touching ? 0 : -GRAVITY) - jolt.y), (float) -jolt.z);
        turn.conjugate(new Quaternionf()).transform(felt);
        felt.x = -felt.x;
        felt.y = -felt.y;
        Quaternionf turned = wasTurn.conjugate(new Quaternionf()).mul(turn);
        if (turned.w < 0) turned.set(-turned.x, -turned.y, -turned.z, -turned.w);
        float spinX = -2F * turned.x, spinZ = 2F * turned.z;
        for (Limb limb : limbs.values()) {
            float way = limb.kind == Kind.HEAD ? -1F : 1F;
            float pullX = way * felt.z, pullZ = -way * felt.x;
            limb.speedX += pullX * 1.6F - spinX * 0.5F;
            limb.speedZ += pullZ * 1.6F - spinZ * 0.5F;
            float back = touching ? 0.16F : 0.05F;
            limb.speedX += (limb.splayX - limb.x) * back;
            limb.speedZ += (limb.splayZ - limb.z) * back;
            limb.speedX *= 0.78F;
            limb.speedZ *= 0.78F;
            float reach = limb.reach();
            limb.x = Math.clamp(limb.x + limb.speedX, -reach, reach);
            limb.z = Math.clamp(limb.z + limb.speedZ, -reach, reach);
        }
    }

    /** Bends the limbs up off the ground, and lifts the body by whatever is left under it. */
    private void keepOut(Ground ground, double lifted) {
        double deepest = 0;
        for (Limb limb : limbs.values()) {
            if (limb.joint == null) continue;
            if (phase != Phase.SETTLING) bend(ground, limb);
            for (Vector3d corner : corners(limb, limb.x, limb.z)) deepest = Math.max(deepest, underfoot(ground, corner));
        }
        for (Vector3f corner : shape.trunk()) deepest = Math.max(deepest, underfoot(ground, inWorld(corner)));
        lift = Math.max(deepest - SLACK, lift - 0.05) * lifted;
        if (lift < 0) lift = 0;
    }

    private static double underfoot(Ground ground, Vector3d at) {
        double depth = ground.depth(at.x, at.y, at.z);
        return depth >= WALL ? 0 : depth;
    }

    /** A little at a time, whichever way brings it out soonest, and no further than out. */
    private void bend(Ground ground, Limb limb) {
        for (int go = 0; go < 10; go++) {
            double now = buried(ground, limb, limb.x, limb.z);
            if (now <= 0) return;
            float reach = limb.reach(), toX = limb.x, toZ = limb.z;
            double best = now - 1.0E-4;
            for (int way = 0; way < 4; way++) {
                float by = (way & 1) == 0 ? BEND : -BEND;
                float x = way < 2 ? Math.clamp(limb.x + by, -reach, reach) : limb.x;
                float z = way < 2 ? limb.z : Math.clamp(limb.z + by, -reach, reach);
                double then = buried(ground, limb, x, z);
                if (then < best) {
                    best = then;
                    toX = x;
                    toZ = z;
                }
            }
            if (toX == limb.x && toZ == limb.z) return;
            for (int half = 0; half < 3 && best <= 0; half++) {
                float x = (limb.x + toX) / 2, z = (limb.z + toZ) / 2;
                if (buried(ground, limb, x, z) > 0) break;
                toX = x;
                toZ = z;
            }
            if (toX != limb.x) limb.speedX = 0;
            if (toZ != limb.z) limb.speedZ = 0;
            limb.x = toX;
            limb.z = toZ;
        }
    }

    private double buried(Ground ground, Limb limb, float x, float z) {
        double sum = 0;
        for (Vector3d corner : corners(limb, x, z)) {
            sum += Math.max(0, ground.depth(corner.x, corner.y, corner.z) - SLACK);
        }
        return sum;
    }

    private List<Vector3d> corners(Limb limb, float x, float z) {
        List<Vector3f> own = new ArrayList<>(limb.joint.corners().size());
        limb.joint.corners(x, z, own);
        List<Vector3d> found = new ArrayList<>(own.size());
        for (Vector3f corner : own) found.add(inWorld(corner));
        return found;
    }

    private Vector3d inWorld(Vector3f corner) {
        return turn.transform(new Vector3d(corner).sub(shapeMiddle)).add(middle);
    }

    /** Every corner of the body as it is drawn. */
    List<Vector3d> drawn() {
        List<Vector3d> all = new ArrayList<>();
        for (Vector3f corner : shape.trunk()) all.add(inWorld(corner));
        for (Limb limb : limbs.values()) if (limb.joint != null) all.addAll(corners(limb, limb.x, limb.z));
        for (Vector3d corner : all) corner.y += lift;
        return all;
    }

    double lift() { return lift; }

    /** From the feet to the middle, in the body's own frame. */
    public Vector3f shapeMiddle() { return shapeMiddle; }

    public Vector3d middle(float partial) {
        return wasMiddle.lerp(middle, partial, new Vector3d()).add(0, wasLift + (lift - wasLift) * partial, 0);
    }

    public Quaternionf turn(float partial) {
        return wasTurn.slerp(turn, partial, new Quaternionf());
    }

    /** How limp it is, 0 to 1: the pose it died in lets go over its first moments. */
    public float limp(float partial) {
        return Math.min(1F, (age + partial) / 5F);
    }

    /** 1 until it fades. */
    public float shown(float partial) {
        return phase == Phase.FADING ? Math.max(0F, 1F - (inPhase + partial) / FADING) : phase == Phase.DONE ? 0F : 1F;
    }

    public boolean fading() { return phase == Phase.FADING; }

    public boolean done() { return phase == Phase.DONE; }

    public int age() { return age; }
}
