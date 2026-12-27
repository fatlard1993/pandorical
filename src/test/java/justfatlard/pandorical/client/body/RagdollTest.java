package justfatlard.pandorical.client.body;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

class RagdollTest {
	/** Flat ground at 0, and a wall from x = 2 on. */
	private static final Ragdoll.Ground YARD = (from, to) -> {
		boolean hit = false;
		if (to.y < 0) {
			to.y = 0;
			hit = true;
		}
		if (to.x > 2) {
			to.x = 2;
			hit = true;
		}
		return hit;
	};

	private static final Vector3f PLAYER = new Vector3f(0.51F, 1.8F, 0.25F);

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
				assertTrue(height > 0.05 && height < 0.45, "lies at " + height);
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
