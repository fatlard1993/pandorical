package justfatlard.pandorical.client.body;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

class RagdollTest {
	/** Flat ground at 0, and a wall from x = 2 on. As in the world, what is already in the ground is not stopped by it. */
	private static final Ragdoll.Ground YARD = new Ragdoll.Ground() {
		@Override
		public boolean stop(Vector3d from, Vector3d to) {
			boolean hit = false;
			if (to.y < 0 && from.y >= 0) {
				to.y = 0;
				hit = true;
			}
			if (to.x > 2) {
				to.x = 2;
				hit = true;
			}
			return hit;
		}

		@Override
		public double depth(double x, double y, double z) {
			return x > 2 ? Ragdoll.NO_TOP : Math.max(0, -y);
		}
	};

	/** Flat ground at 0, but for a step up of half a block. */
	private static final Ragdoll.Ground STEP = new Ragdoll.Ground() {
		private double top(double x) { return x > 0.7 ? 0.5 : 0; }

		@Override
		public boolean stop(Vector3d from, Vector3d to) {
			if (to.y >= top(to.x)) return false;
			if (from.y >= top(to.x) - 1.0E-3 || top(to.x) == 0) to.y = top(to.x);
			else to.x = from.x;
			if (to.y < top(to.x)) to.y = top(to.x);
			return true;
		}

		@Override
		public double depth(double x, double y, double z) {
			return Math.max(0, top(x) - y);
		}
	};

	private static final BodyShape PLAYER = person();

	/** The player's model in blocks: trunk, head, arms and legs, hung from where the game hangs them. */
	private static BodyShape person() {
		BodyShape.Measure made = new BodyShape.Measure();
		corners(made.trunk, -4, 12, -2, 4, 24, 2);
		limb(made, "/head", 0, 24, -4, 0, -4, 4, 8, 4);
		limb(made, "/right_arm", 5, 22, -1, -10, -2, 3, 2, 2);
		limb(made, "/left_arm", -5, 22, -3, -10, -2, 1, 2, 2);
		limb(made, "/right_leg", 2, 12, -2, -12, -2, 2, 0, 2);
		limb(made, "/left_leg", -2, 12, -2, -12, -2, 2, 0, 2);
		return made.shape();
	}

	private static BodyShape cow() {
		BodyShape.Measure made = new BodyShape.Measure();
		corners(made.trunk, -6, 12, -8, 6, 22, 10);
		limb(made, "/head", 0, 20, -4, -4, -6, 4, 4, 0, -8);
		for (int i = 0; i < 4; i++) limb(made, "/leg" + i, (i & 1) == 0 ? 4 : -4, 12, -2, -12, -2, 2, 0, 2, i < 2 ? -6 : 7);
		return made.shape();
	}

	/** Its arms hang far below where it stands, in the ground from the first when it dies on land. */
	private static BodyShape squid() {
		BodyShape.Measure made = new BodyShape.Measure();
		corners(made.trunk, -6, 0, -6, 6, 13, 6);
		for (int i = 0; i < 8; i++) {
			double around = i * Math.PI / 4;
			limb(made, "/tentacle" + i, (float) Math.cos(around) * 5, -2, -1, -18, -1, 1, 0, 1, (float) Math.sin(around) * 5);
		}
		return made.shape();
	}

	private static void limb(BodyShape.Measure made, String name, float x, float y, float x0, float y0, float z0, float x1, float y1, float z1, float... z) {
		java.util.List<Vector3f> corners = new java.util.ArrayList<>();
		corners(corners, x0, y0, z0, x1, y1, z1);
		made.joint(name, name.equals("/head") ? Ragdoll.Kind.HEAD : Ragdoll.Kind.LIMB, new BodyShape.Joint(new org.joml.Matrix4f(),
			new Vector3f(x, y, z.length > 0 ? z[0] : 0).div(16F), new Vector3f(), new Vector3f(1), corners));
	}

	private static void corners(java.util.List<Vector3f> into, float x0, float y0, float z0, float x1, float y1, float z1) {
		for (int i = 0; i < 8; i++) into.add(new Vector3f((i & 1) == 0 ? x0 : x1, (i & 2) == 0 ? y0 : y1, (i & 4) == 0 ? z0 : z1).div(16F));
	}

	@Test
	void noPartOfItIsDrawnInTheGround() {
		for (BodyShape shape : new BodyShape[] {person(), cow(), squid()}) {
			for (Ragdoll.Ground ground : new Ragdoll.Ground[] {YARD, STEP}) {
				for (long seed = 0; seed < 40; seed++) {
					for (Vector3d push : new Vector3d[] {new Vector3d(), new Vector3d(0.2, 0.15, 0), new Vector3d(-0.4, 0.3, 0.3), new Vector3d(0.1, 0.3, -0.4)}) {
						Ragdoll body = new Ragdoll(new Vector3d(-0.3, 0.01, 0), new Quaternionf(), shape, push, null, seed);
						double off = 0;
						while (!body.fading()) {
							body.tick(ground, false);
							off = Double.MAX_VALUE;
							for (Vector3d corner : body.drawn()) {
								double depth = ground.depth(corner.x, corner.y, corner.z);
								// A limb caught in the side of the step or the wall is left there: up is no way out.
								boolean caught = corner.x > (ground == STEP ? 0.7 : 2) && depth + body.lift() >= Ragdoll.WALL;
								assertTrue(caught || depth < 0.05, "in the ground by " + depth + " at " + body.age() + ", seed " + seed + " push " + push);
								off = Math.min(off, corner.y);
							}
						}
						assertTrue(off < 0.12 || ground == STEP, "lies off the ground by " + off + ", seed " + seed + " push " + push);
					}
				}
			}
		}
	}

	@Test
	void aCowEndsUpOnItsSide() {
		for (long seed = 0; seed < 40; seed++) {
			for (Vector3d push : new Vector3d[] {new Vector3d(), new Vector3d(0.2, 0.24, 0.02), new Vector3d(0, 0.3, 0.4), new Vector3d(-0.4, 0.3, -0.3)}) {
				Ragdoll body = new Ragdoll(new Vector3d(0, 0.01, 0), new Quaternionf(), cow(), push, null, seed);
				while (!body.fading()) body.tick(YARD, false);
				float side = body.turn(1F).transform(new Vector3f(1, 0, 0)).y;
				assertTrue(Math.abs(side) > 0.85, "a cow lies with its side at " + side + ", seed " + seed + " push " + push);
			}
		}
	}

	@Test
	void aLimbAtRestLiesStill() {
		for (long seed = 0; seed < 40; seed++) {
			Ragdoll body = player(new Vector3d(0.2, 0.15, 0.1), null, seed);
			Ragdoll.Limb arm = body.limb("/right_arm", Ragdoll.Kind.LIMB);
			float most = 0;
			while (!body.fading()) {
				body.tick(YARD, false);
				if (body.age() > 60) most = Math.max(most, Math.max(Math.abs(arm.x - arm.wasX), Math.abs(arm.z - arm.wasZ)));
			}
			assertTrue(most < 0.1F, "the arm shakes by " + most + ", seed " + seed);
		}
	}

	private static Ragdoll player(Vector3d push, Ragdoll.Rest rest, long seed) {
		return new Ragdoll(new Vector3d(0, 0.01, 0), new Quaternionf(), PLAYER, push, rest, seed);
	}

	@Test
	void aBodyEndsUpLyingOnTheGround() {
		for (long seed = 0; seed < 40; seed++) {
			for (Vector3d push : new Vector3d[] {new Vector3d(), new Vector3d(0.2, 0.15, 0), new Vector3d(-0.4, 0.3, 0.3)}) {
				Ragdoll body = player(push, null, seed);
				while (!body.fading()) {
					body.tick(YARD, false);
					assertTrue(body.age() < 200, "never came to rest");
				}
				Vector3f up = body.turn(1F).transform(new Vector3f(0, 1, 0));
				assertTrue(Math.abs(up.y) < 0.35, "still upright, seed " + seed + " push " + push + ": " + up.y);
				double height = body.middle(1F).y;
				assertTrue(height > 0.05 && height < 0.55, "lies at " + height);
			}
		}
	}

	@Test
	void itGoesTheWayItWasPushedAndNotThroughAWall() {
		Ragdoll free = player(new Vector3d(-0.35, 0.2, 0), null, 3);
		Ragdoll walled = player(new Vector3d(0.7, 0.3, 0), null, 3);
		for (int i = 0; i < Ragdoll.LONGEST; i++) {
			free.tick(YARD, false);
			walled.tick(YARD, false);
			assertTrue(walled.middle(1F).x < 2, "through the wall");
		}
		assertTrue(free.middle(1F).x < -0.8, "went to " + free.middle(1F).x);
	}

	@Test
	void theLimbsSwingAndStayOnTheirJoints() {
		Ragdoll body = player(new Vector3d(0.3, 0.25, 0.1), null, 5);
		Ragdoll.Limb arm = body.limb("/right_arm", Ragdoll.Kind.LIMB);
		float most = 0;
		while (!body.done()) {
			body.tick(YARD, false);
			assertTrue(Math.abs(arm.x) <= 1.3F && Math.abs(arm.z) <= 1.3F);
			most = Math.max(most, Math.max(Math.abs(arm.x), Math.abs(arm.z)));
		}
		assertTrue(most > 0.25F, "the arm hung still: " + most);
	}

	@Test
	void aFigureIsWhereTheBodyComesToRest() {
		Ragdoll.Rest rest = new Ragdoll.Rest(new Vector3d(0.5, 0.12, 0.4), new Quaternionf().rotationZ((float) (Math.PI / 2)));
		Ragdoll body = player(new Vector3d(-0.6, 0.3, 0), rest, 9);
		while (!body.done()) {
			body.tick(YARD, false);
			assertTrue(body.age() < 200);
			assertTrue(body.middle(1F).distance(rest.middle()) < 3.5, "thrown out of reach of its figure");
		}
		assertEquals(0, body.middle(1F).distance(rest.middle()), 1.0E-4);
		assertEquals(1, Math.abs(body.turn(1F).dot(rest.turn())), 1.0E-4);
	}
}
