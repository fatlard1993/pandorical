package justfatlard.pandorical.client.animation;

import justfatlard.pandorical.client.settings.ClientPrefs;
import justfatlard.pandorical.client.api.ClientSettingsApi;
import justfatlard.pandorical.push.EntityOrientations;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Quaternionfc;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * What a rider of a minecart sees as the track turns under them: the view carried round the
 * turns, and tipped onto walls and ceilings, both eased so a fast cart can be followed by eye.
 *
 * <p>The carrying is a turn added to the rider's yaw each tick, as much as the cart's heading
 * turned, eased over a few ticks. It is added on top of wherever the mouse has put the view and
 * never sets it, so the rider looks about freely and the cart carries that look round with it.
 * A cart that runs back the way it came does not spin the rider round to face it.
 *
 * <p>The tipping is the vehicle's turn as {@link EntityOrientations#tilt} gives it, eased toward
 * over a tenth of a second or so instead of a tick, and eased back to level when the vehicle stops
 * being turned. The heading it is reckoned against is kept continuous: laid flat, a vehicle's
 * length points backward as readily as forward, and reckoned afresh each frame the heading
 * reversed at the top of a loop, from up the wall to along the ceiling, and swung the view round
 * to face back down the track in a single frame.
 */
public final class RiderView {
	private RiderView() {}

	private static final String FOLLOW_KEY = "rider_view_follows";
	/** The time constant the tipped view eases toward the vehicle's turn with. */
	private static final float TILT_EASE_MILLIS = 100F;
	/** The share of the turn still owed that is taken each tick. */
	private static final float FOLLOW_SHARE = 0.35F;
	/** A heading that swings further than this in a tick has reversed, not turned. */
	private static final float REVERSED = 100F;
	/** Slower than this, in blocks a tick, a cart has no heading to read off its going. */
	private static final double MOVING = 0.01;

	private static Boolean follows;

	private static int tiltVehicle = Integer.MIN_VALUE;
	private static @Nullable Vector3f tiltHeading;
	private static final Quaternionf viewed = new Quaternionf();
	/** The tip the view was easing toward last frame, to tell which way round the vehicle is turning. */
	private static final Quaternionf lastTarget = new Quaternionf();
	private static long lastFrame;

	private static int followVehicle = Integer.MIN_VALUE;
	private static @Nullable Vector3f followHeading;
	private static @Nullable Vec3 lastPosition;
	private static float lastYaw = Float.NaN;
	private static float owed;

	/** On Pandorical's page, under the heading {@link justfatlard.pandorical.client.settings.PandoricalPage} has open. */
	public static void settings(ClientSettingsApi.Group group) {
		group.toggle(FOLLOW_KEY, "Riders' view follows the track",
			"Riding a minecart, the view is carried round its turns and still looks wherever the mouse puts it; off leaves the turning to you",
			RiderView::follows, RiderView::setFollows);
	}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(RiderView::tick);
	}

	public static boolean follows() {
		if (follows == null) follows = ClientPrefs.getBoolean(FOLLOW_KEY, true);
		return follows;
	}

	private static void setFollows(boolean on) {
		follows = on;
		ClientPrefs.set(FOLLOW_KEY, on);
	}

	/**
	 * The tip to give the view of someone riding {@code vehicle}, eased, as of this frame; null
	 * once it has come back to level with the vehicle no longer turned.
	 */
	public static @Nullable Quaternionfc tilt(Entity vehicle) {
		long now = System.nanoTime();
		float elapsed = lastFrame == 0 ? Float.MAX_VALUE : (now - lastFrame) / 1.0e6F;
		lastFrame = now;
		if (vehicle.getId() != tiltVehicle) {
			tiltVehicle = vehicle.getId();
			tiltHeading = null;
			viewed.identity();
			lastTarget.identity();
		}
		Quaternionfc turned = ClientOrientations.now(vehicle.getId());
		Quaternionf target = new Quaternionf();
		if (turned == null) {
			tiltHeading = null;
		} else {
			tiltHeading = continuing(tiltHeading, turned);
			target = EntityOrientations.tilt(turned, tiltHeading);
		}
		ease(target, 1F - (float) Math.exp(-elapsed / TILT_EASE_MILLIS));
		if (turned == null && Math.abs(viewed.w) > 0.99999F) {
			viewed.identity();
			return null;
		}
		return viewed;
	}

	/**
	 * The view turned {@code share} of the way to {@code target}, round the way the vehicle is
	 * turning. The view trails the vehicle, by about half a turn round a loop at speed, and the
	 * shorter way to the vehicle from more than a quarter turn behind can be back the way it came:
	 * eased that way, a rider coming down the last wall of a loop onto the floor swung back up
	 * over their head to face up the track, since that was a hair nearer than on round to the
	 * front. So past a quarter turn, if the shorter way runs against the way the vehicle turned
	 * since the last frame, the view goes on round the other way.
	 */
	private static void ease(Quaternionf target, float share) {
		viewed.set(eased(viewed, lastTarget, target, share));
		lastTarget.set(target);
	}

	/**
	 * One step of {@link #ease}: the view {@code viewed} turned {@code share} of the way to
	 * {@code target}, which was at {@code lastTarget} the frame before.
	 */
	public static Quaternionf eased(Quaternionfc viewed, Quaternionfc lastTarget, Quaternionfc target, float share) {
		Quaternionf remaining = new Quaternionf(target).mul(new Quaternionf(viewed).conjugate());
		if (remaining.w < 0) remaining.set(-remaining.x, -remaining.y, -remaining.z, -remaining.w);
		Quaternionf moved = new Quaternionf(target).mul(new Quaternionf(lastTarget).conjugate());
		if (moved.w < 0) moved.set(-moved.x, -moved.y, -moved.z, -moved.w);
		float angle = 2F * (float) Math.acos(Math.min(1F, remaining.w));
		float along = remaining.x * moved.x + remaining.y * moved.y + remaining.z * moved.z;
		float sin = (float) Math.sin(angle / 2);
		if (angle <= (float) Math.PI / 2 || along >= -1.0e-6F || sin < 1.0e-6F) {
			return new Quaternionf(viewed).slerp(target, share);
		}
		// The same axis, round the long way: a turn of angle less a whole turn
		float x = remaining.x / sin, y = remaining.y / sin, z = remaining.z / sin;
		float longWay = angle - 2F * (float) Math.PI;
		return new Quaternionf(viewed).premul(new Quaternionf().rotationAxis(longWay * share, x, y, z)).normalize();
	}

	/** The vehicle's heading laid flat, turned end for end where that keeps it nearer the one it had. */
	private static Vector3f continuing(@Nullable Vector3f had, Quaternionfc turned) {
		Vector3f heading = EntityOrientations.heading(turned);
		if (had != null && heading.dot(had) < 0) heading.negate();
		return heading;
	}

	private static void tick(Minecraft client) {
		LocalPlayer player = client.player;
		Entity vehicle = player == null ? null : player.getVehicle();
		if (!(vehicle instanceof AbstractMinecart) || !follows()) {
			forgetFollowing();
			return;
		}
		if (vehicle.getId() != followVehicle) {
			forgetFollowing();
			followVehicle = vehicle.getId();
		}

		float yaw = Float.NaN;
		Quaternionfc turned = ClientOrientations.now(vehicle.getId());
		Vec3 position = vehicle.position();
		if (turned != null) {
			followHeading = continuing(followHeading, turned);
			yaw = yawOf(followHeading.x, followHeading.z);
		} else {
			followHeading = null;
			if (lastPosition != null) {
				Vec3 going = position.subtract(lastPosition);
				if (going.horizontalDistance() > MOVING) yaw = yawOf((float) going.x, (float) going.z);
			}
		}
		lastPosition = position;

		if (!Float.isNaN(yaw)) {
			if (!Float.isNaN(lastYaw)) {
				float turn = Mth.wrapDegrees(yaw - lastYaw);
				if (Math.abs(turn) <= REVERSED) owed += turn;
			}
			lastYaw = yaw;
		}
		float step = Math.abs(owed) < 0.05F ? owed : owed * FOLLOW_SHARE;
		owed -= step;
		if (step != 0) player.setYRot(player.getYRot() + step);
	}

	private static float yawOf(float x, float z) {
		return (float) (Mth.atan2(-x, z) * Mth.RAD_TO_DEG);
	}

	private static void forgetFollowing() {
		followVehicle = Integer.MIN_VALUE;
		followHeading = null;
		lastPosition = null;
		lastYaw = Float.NaN;
		owed = 0;
	}
}
