package justfatlard.pandorical.client.body;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;

import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;

/**
 * One limp body: a box of eight points held rigid, dropped on the world's blocks, with limbs that
 * hang and lag as it turns. Arithmetic only, twenty steps a second; nothing here knows the game, so
 * it is tested without one.
 *
 * <p>Two frames. The body's own has its feet at -y, its head at +y and its face to -z. A limb's turn is
 * in the model's, which is that frame with x and y reversed, as the game draws models.
 */
public final class Ragdoll {

    /** The world's solid blocks: a point going from one place to another, stopped at what is in between. */
    @FunctionalInterface
    public interface Ground {
        /** Moves {@code to} back out of anything solid and says whether it had to. */
        boolean stop(Vector3d from, Vector3d to);
    }

    /** How a limb hangs: down from its joint, or a head, up from it. */
    public enum Kind { LIMB, HEAD }

    /** Turns to add to a limb's own, in radians. */
    public static final class Limb {
        final Kind kind;
        final float splayX, splayZ;
        float x, z, wasX, wasZ;
        private float speedX, speedZ;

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

    private final Vector3d[] at = new Vector3d[8];
    private final Vector3d[] speed = new Vector3d[8];
    private final Vector3d[] old = new Vector3d[8];
    private final double[][] apart = new double[8][8];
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
     * @param size  width, height and depth
     * @param push  blocks a tick
     * @param rest  null for one that fades where it lands
     */
    public Ragdoll(Vector3d feet, Quaternionf turn, Vector3f size, Vector3d push, Rest rest, long seed) {
        this.random = new Random(seed);
        this.rest = rest;
        this.turn.set(turn);
        this.middle.set(feet).add(turn.transform(new Vector3d(0, size.y / 2, 0)));
        for (int i = 0; i < 8; i++) {
            Vector3d corner = new Vector3d((i & 1) == 0 ? -size.x / 2 : size.x / 2, (i & 2) == 0 ? -size.y / 2 : size.y / 2,
                (i & 4) == 0 ? -size.z / 2 : size.z / 2);
            at[i] = turn.transform(corner).add(middle);
            old[i] = new Vector3d(at[i]);
        }
        for (int i = 0; i < 8; i++) for (int j = 0; j < 8; j++) apart[i][j] = at[i].distance(at[j]);

        // Over the way it was pushed, or backwards when it only dropped; and never quite straight.
        Vector3d way = new Vector3d(push.x, 0, push.z);
        double hard = way.length();
        if (hard < 0.03) turn.transform(way.set((random.nextDouble() - 0.5) * 0.8, 0, 1)).normalize();
        else way.normalize();
        double over = (0.075 + Math.min(hard, 0.7) * 0.16) * 1.8 / Math.max(1.0, size.y);
        Vector3d spin = new Vector3d(way.z, 0, -way.x).mul(over).add(0, (random.nextDouble() - 0.5) * 0.12, 0);
        for (int i = 0; i < 8; i++) {
            Vector3d arm = new Vector3d(at[i]).sub(middle);
            speed[i] = spin.cross(arm, new Vector3d()).add(push);
        }
        remember();
    }

    public Limb limb(String name, Kind kind) {
        return limbs.computeIfAbsent(name, key -> kind == Kind.HEAD
            ? new Limb(kind, 0F, spread(0.3F))
            : new Limb(kind, spread(0.35F), spread(0.5F)));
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
                if (inPhase >= SETTLING) go(Phase.DONE);
            }
            case LYING -> { if (inPhase >= LYING) go(Phase.FADING); }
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
            boolean[] hit = new boolean[8];
            for (int i = 0; i < 8; i++) {
                old[i].set(at[i]);
                speed[i].y -= (wet ? GRAVITY * 0.15 : GRAVITY) * step;
                speed[i].mul(wet ? 0.95 : 0.995);
                if (rest != null) drawHome(speed[i], step);
                at[i].fma(step, speed[i]);
            }
            for (int h = 0; h < HOLDS; h++) {
                for (int i = 0; i < 8; i++) for (int j = i + 1; j < 8; j++) hold(i, j);
                for (int i = 0; i < 8; i++) hit[i] |= ground.stop(old[i], at[i]);
            }
            for (int i = 0; i < 8; i++) {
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

    public Vector3d middle(float partial) {
        return wasMiddle.lerp(middle, partial, new Vector3d());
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
