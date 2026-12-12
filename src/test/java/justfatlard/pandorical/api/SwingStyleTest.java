package justfatlard.pandorical.api;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The heavy swing's curve: held back, snapped through by half way, eased to rest, and never a jump. */
class SwingStyleTest {
	private static final SwingStyle HEAVY = SwingStyle.HEAVY;

	/** The game's first-person swing reach at a progress: its furthest at a quarter of the way. */
	private static double reach(double q) {
		return Math.sin(Math.sqrt(q) * Math.PI);
	}

	@Test
	void holdsTheGameSwingThroughTheWindUp() {
		for (float p = 0F; p < HEAVY.windUp(); p += 0.01F) {
			assertEquals(0F, HEAVY.progress(p), 1e-6F, "the game's swing moved during the wind-up, at " + p);
		}
	}

	@Test
	void lagsTheGameSwingEarly() {
		for (float p = 0.05F; p <= 0.35F; p += 0.01F) {
			assertTrue(reach(HEAVY.progress(p)) < reach(p) - 0.2,
				"at " + p + " the heavy swing reaches " + reach(HEAVY.progress(p)) + ", the game's " + reach(p));
		}
	}

	@Test
	void landsTheBlowBeforeMiningRestartsTheSwing() {
		// Held to mine, the next swing starts half way through this one.
		float landed = HEAVY.windUp() + HEAVY.snap();
		assertTrue(landed <= 0.5F, "the snap ends at " + landed + ", after mining has restarted the swing");
		assertTrue(HEAVY.progress(landed) >= 0.25F, "the snap ends at " + HEAVY.progress(landed) + ", short of the strike");
		assertTrue(reach(HEAVY.progress(0.5F)) >= reach(0.5F), "by half way the heavy swing has not caught the game's up");
	}

	@Test
	void snapsFasterThanItSettles() {
		float snapRate = HEAVY.landing() / HEAVY.snap();
		float settleRate = (1F - HEAVY.landing()) / (1F - HEAVY.windUp() - HEAVY.snap());
		assertTrue(snapRate > 1.5F * settleRate, "snaps at " + snapRate + ", settles at " + settleRate);
	}

	@Test
	void runsFromRestToRestWithoutAJump() {
		assertEquals(0F, HEAVY.progress(0F), 1e-6F);
		assertEquals(1F, HEAVY.progress(1F), 1e-6F);
		assertEquals(1F, HEAVY.progress(1.2F), 1e-6F, "a swing lerped past its end is not held at its end");
		float last = 0F;
		for (float p = 0F; p <= 1F; p += 0.001F) {
			float now = HEAVY.progress(p);
			assertTrue(now >= last - 1e-6F, "the swing went back at " + p);
			assertTrue(now - last < 0.02F, "the swing jumped at " + p);
			last = now;
		}
	}

	@Test
	void drawsBackThenLetsGoByTheEndOfTheSnap() {
		assertEquals(0F, HEAVY.drawBack(0F), 1e-6F);
		assertEquals(1F, HEAVY.drawBack(HEAVY.windUp()), 1e-6F);
		assertEquals(0F, HEAVY.drawBack(HEAVY.windUp() + HEAVY.snap()), 1e-6F);
		assertEquals(0F, HEAVY.drawBack(0.8F), 1e-6F);
		assertTrue(HEAVY.cockDegrees(HEAVY.windUp() * 0.5F) > HEAVY.cockBack() * 0.5F, "the draw-back is slow to rise");
		float last = 0F;
		for (float p = 0F; p <= 1F; p += 0.001F) {
			float now = HEAVY.drawBack(p);
			assertTrue(Math.abs(now - last) < 0.04F, "the draw-back jumped at " + p);
			last = now;
		}
	}

	@Test
	void refusesWhatItCannotDrawAndClampsWhatAClientIsSent() {
		assertThrows(IllegalArgumentException.class, () -> new SwingStyle(0.6F, 0.5F, 0.3F, 90F));
		assertThrows(IllegalArgumentException.class, () -> new SwingStyle(0.3F, 0.15F, 0.3F, Float.NaN));
		SwingStyle wide = SwingStyle.clamped(0.9F, 0.9F, 2F, 400F);
		assertTrue(wide.windUp() + wide.snap() <= 0.9F + 1e-6F);
		assertEquals(150F, wide.cockBack(), 1e-6F);
		SwingStyle none = SwingStyle.clamped(0F, 0.1F, 0.3F, 90F);
		assertEquals(0F, none.drawBack(0.05F), 1e-6F, "with no wind-up there is nothing to draw back");
	}

	@Test
	void aHeldSwingIsAShallowQuickChop() {
		SwingStyle held = HEAVY.held();
		assertTrue(held.cockBack() <= HEAVY.cockBack() * 0.5F, "a held swing draws back " + held.cockBack());
		assertTrue(held.windUp() + held.snap() < HEAVY.windUp() + HEAVY.snap(), "a held swing lands no sooner");
		assertEquals(HEAVY.landing(), held.landing(), 1e-6F, "a held swing lands somewhere else");
		assertTrue(held.progress(held.windUp() + held.snap()) >= 0.25F, "a held swing never lands the blow");
	}
}
