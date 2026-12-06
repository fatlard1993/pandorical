package justfatlard.pandorical.gametest;

import justfatlard.pandorical.client.animation.RiderView;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import org.joml.Quaternionf;

/**
 * A rider's view, trailing its cart far round a loop, goes on round the way the cart is turning
 * rather than back the shorter way over the rider's head; and takes the shorter way as before when
 * it trails by under a quarter turn, or when the cart is not turning. Checked on the easing step
 * itself: a ride samples the camera once a tick, and the swing back lasts only a few frames.
 */
public final class RiderViewEases implements FabricClientGameTest {
	private static final float DEGREE = (float) Math.PI / 180F;

	@Override
	public void runTest(ClientGameTestContext context) {
		// The cart turned 5 degrees further round since the last frame; the view sits behind it.
		check(turn(190, 5) > 0, "a view trailing by 190 degrees took the shorter way back, 170 degrees against the turn");
		check(turn(260, 5) > 0, "a view trailing by 260 degrees took the shorter way back, 100 degrees against the turn");
		check(turn(280, 5) < 0, "a view 80 degrees from its target went the long way round");
		check(turn(100, 5) > 0, "a view trailing by 100 degrees went the long way round");
		check(turn(260, 0) < 0, "with the cart not turning, a view 100 degrees from its target went the long way round");
		System.out.println("[pandorical-test] rider view eases passed");
	}

	/**
	 * How far, in radians and signed round the turn's axis, the view moves in one step when the
	 * target is {@code aheadDegrees} on round from it and turned {@code movedDegrees} more since the
	 * last frame: positive is on round with the turn, negative back against it.
	 */
	private static float turn(float aheadDegrees, float movedDegrees) {
		Quaternionf viewed = new Quaternionf().rotationX(0.3F);
		Quaternionf target = new Quaternionf().rotationY(aheadDegrees * DEGREE).mul(viewed);
		Quaternionf lastTarget = new Quaternionf().rotationY(-movedDegrees * DEGREE).mul(target);
		Quaternionf next = RiderView.eased(viewed, lastTarget, target, 0.1F);
		Quaternionf step = new Quaternionf(next).mul(new Quaternionf(viewed).conjugate());
		if (step.w < 0) step.set(-step.x, -step.y, -step.z, -step.w);
		return 2F * (float) Math.atan2(step.y, step.w);
	}

	private static void check(boolean ok, String complaint) {
		if (!ok) throw new AssertionError(complaint);
	}
}
