package justfatlard.pandorical.api;

/**
 * How a swing is drawn: the hand held back and drawn up for the first part of the swing, then
 * snapped through the strike, then eased back to rest. Only the drawing: how long the swing lasts,
 * and everything it does, are the game's.
 *
 * <p>Every share is of the swing's length, which is the held item's attack animation duration
 * (vanilla's is 6 ticks; a heavy swing reads best at 8 to 12). Holding the button down to mine
 * starts the next swing about half way through the last, so whatever should be seen while mining
 * has to be over by then: {@code windUp + snap} at most 0.5 or so.
 *
 * <p>The curve, for a swing {@code p} of the way through:
 * <ul>
 * <li>wind-up, {@code p < windUp}: the game's swing has not started; the arm is drawn back
 *     {@code cockBack} degrees, easing in fast and hanging at the top.</li>
 * <li>snap, the next {@code snap}: the draw-back lets go and the game's swing runs, both
 *     accelerating, until the swing is {@code landing} of the way through its own motion. The game's
 *     swing is at its furthest about a quarter of the way through, so a landing just past that
 *     lands the blow at the end of the snap.</li>
 * <li>settle, the rest: the game's swing eases out from {@code landing} back to rest.</li>
 * </ul>
 *
 * <p>{@code cockBack} is the third-person arm's lift, in degrees, from wherever the pose would hold
 * it; the first-person hand is drawn up and tipped back by the same share of it, foreshortened.
 * Negative pushes forward instead.
 *
 * @param windUp   share of the swing spent drawn back, 0 to 0.6
 * @param snap     share spent snapping through, 0.02 to 0.5; {@code windUp + snap} at most 0.9
 * @param landing  how far through the game's own swing the snap carries it, 0.05 to 0.95
 * @param cockBack the arm's lift at the top of the wind-up, in degrees, -150 to 150
 */
public record SwingStyle(float windUp, float snap, float landing, float cockBack) {

	/**
	 * A heavy tool: held back for the first three tenths, snapped through in the next 0.15, landing
	 * just past the furthest point of the game's own swing, then a long settle. The arm lifts 110
	 * degrees, over the shoulder. Meant for a swing of about 10 ticks: a 3-tick wind-up, a snap of a
	 * tick and a half.
	 */
	public static final SwingStyle HEAVY = new SwingStyle(0.30F, 0.15F, 0.30F, 110F);

	/**
	 * A swing that starts while the last is still under way, as holding the button to mine starts one
	 * every half swing, keeps this share of the wind-up and of the draw-back, and snaps in
	 * {@link #HELD_SNAP} of the time: a steady chop rather than a fresh wind-up every half swing.
	 */
	public static final float HELD_WIND_UP = 0.3F;
	/** @see #HELD_WIND_UP */
	public static final float HELD_DRAW_BACK = 0.3F;
	/** @see #HELD_WIND_UP */
	public static final float HELD_SNAP = 0.7F;

	/** How much of a third-person lift a first-person hand tips back by. */
	public static final float FIRST_PERSON_SHARE = 0.3F;

	public SwingStyle {
		check(windUp, 0F, 0.6F, "windUp");
		check(snap, 0.02F, 0.5F, "snap");
		check(landing, 0.05F, 0.95F, "landing");
		check(cockBack, -150F, 150F, "cockBack");
		if (windUp + snap > 0.9F + 1e-6F) {
			throw new IllegalArgumentException("windUp + snap is " + (windUp + snap) + ", past 0.9: nothing left to settle");
		}
	}

	/**
	 * The same style with every value brought into range rather than refused: what a client makes
	 * of a style a newer server might allow wider.
	 */
	public static SwingStyle clamped(float windUp, float snap, float landing, float cockBack) {
		float w = clamp(windUp, 0F, 0.6F);
		float s = clamp(snap, 0.02F, Math.min(0.5F, 0.9F - w));
		return new SwingStyle(w, s, clamp(landing, 0.05F, 0.95F), clamp(cockBack, -150F, 150F));
	}

	/**
	 * This style for a swing that starts while the last is still under way: a short, shallow
	 * draw-back and a quicker snap, landing in the same place.
	 */
	public SwingStyle held() {
		return new SwingStyle(windUp * HELD_WIND_UP, Math.max(0.02F, snap * HELD_SNAP), landing, cockBack * HELD_DRAW_BACK);
	}

	/**
	 * Where the game's own swing is drawn, 0 to 1, at {@code p} of the way through the swing. 0
	 * through the wind-up, {@link #landing} at the end of the snap, 1 at the end.
	 */
	public float progress(float p) {
		p = clamp(p, 0F, 1F);
		if (p < windUp) return 0F;
		float snapEnd = windUp + snap;
		if (p < snapEnd) {
			float t = (p - windUp) / snap;
			return landing * t * t;
		}
		float t = (p - snapEnd) / (1F - snapEnd);
		float out = 1F - (1F - t) * (1F - t);
		return landing + (1F - landing) * out;
	}

	/** How far drawn back, 0 to 1, at {@code p} of the way through: rising through the wind-up, gone by the end of the snap. */
	public float drawBack(float p) {
		p = clamp(p, 0F, 1F);
		if (p < windUp) {
			float t = p / windUp;
			return 1F - (1F - t) * (1F - t);
		}
		float snapEnd = windUp + snap;
		if (p < snapEnd && windUp > 0F) {
			float t = (p - windUp) / snap;
			return 1F - t * t;
		}
		return 0F;
	}

	/** The arm's lift in degrees at {@code p} of the way through. */
	public float cockDegrees(float p) {
		return cockBack * drawBack(p);
	}

	private static void check(float value, float min, float max, String name) {
		if (!Float.isFinite(value) || value < min || value > max) {
			throw new IllegalArgumentException(name + " is " + value + ", outside " + min + " to " + max);
		}
	}

	private static float clamp(float value, float min, float max) {
		if (!Float.isFinite(value)) return min;
		return Math.max(min, Math.min(max, value));
	}
}
