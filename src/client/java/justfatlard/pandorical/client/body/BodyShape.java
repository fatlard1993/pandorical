package justfatlard.pandorical.client.body;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * What a body is made of, as its model has it: the box it falls as, and the corners of its trunk and
 * limbs, which are kept out of the ground. In the body's own frame, measured from its feet.
 *
 * @param topDepth  how deep the box is at its top: a head is deeper than the trunk it lies in line with
 * @param footWidth how wide it is at the bottom: what stands on its legs tips over them, however wide its arms
 */
public record BodyShape(Vector3f min, Vector3f max, float topDepth, float footWidth, List<Vector3f> trunk, Map<String, Joint> joints) {

	/**
	 * A limb where it joins the body. Its corners are in its own frame, and {@code turn} is how it hangs
	 * before anything swings it.
	 */
	public record Joint(Matrix4f parent, Vector3f at, Vector3f turn, Vector3f scale, List<Vector3f> corners) {
		/** Where its corners are with these added to its turn. */
		void corners(float x, float z, List<Vector3f> into) {
			Matrix4f pose = new Matrix4f(parent).translate(at)
				.rotate(new Quaternionf().rotationZYX(turn.z + z, turn.y, turn.x + x)).scale(scale);
			for (Vector3f corner : corners) into.add(pose.transformPosition(corner, new Vector3f()));
		}
	}

	public static BodyShape box(Vector3f size) {
		return new BodyShape(new Vector3f(-size.x / 2, 0, -size.z / 2), new Vector3f(size.x / 2, size.y, size.z / 2), size.z, size.x, List.of(), Map.of());
	}

	Vector3f middle() {
		return min.add(max, new Vector3f()).div(2);
	}

	/** Gathers a model's parts and makes a shape of them. */
	static final class Measure {
		final List<Vector3f> trunk = new ArrayList<>();
		final Map<String, Joint> joints = new HashMap<>();
		private final List<Vector3f> heads = new ArrayList<>();

		void joint(String name, Ragdoll.Kind kind, Joint joint) {
			if (joint.corners.isEmpty()) return;
			joints.put(name, joint);
			if (kind == Ragdoll.Kind.HEAD) joint.corners(0, 0, heads);
		}

		/** Null for a model with nothing to measure. */
		BodyShape shape() {
			List<Vector3f> all = new ArrayList<>(trunk);
			for (Joint joint : joints.values()) joint.corners(0, 0, all);
			if (all.isEmpty()) return null;
			Vector3f min = new Vector3f(), max = new Vector3f(), low = new Vector3f(), high = new Vector3f();
			bounds(trunk.isEmpty() ? all : trunk, min, max);
			bounds(all, low, high);
			float trunkTop = max.y;
			// From its feet: a tail or tentacles may hang lower, and a box begun in the ground falls through it.
			min.y = Math.max(0, low.y);
			max.y = high.y;
			// As wide as its arms: one that could come to rest on its side would lie on the arm under it.
			List<Vector3f> wide = new ArrayList<>(trunk);
			joints.forEach((name, joint) -> { if (!name.endsWith("/head")) joint.corners(0, 0, wide); });
			if (!wide.isEmpty()) {
				bounds(wide, low, high);
				min.x = low.x;
				max.x = high.x;
			}
			List<Vector3f> feet = all.stream().filter(point -> point.y < min.y + 0.1F * (max.y - min.y)).toList();
			bounds(feet, low, high);
			float middleX = (min.x + max.x) / 2;
			float footWidth = Math.min(max.x - min.x, 2 * Math.max(0.1F, Math.max(middleX - low.x, high.x - middleX)));
			float depth = max.z - min.z;
			if (!heads.isEmpty() && !trunk.isEmpty()) {
				bounds(heads, low, high);
				float middle = (min.z + max.z) / 2;
				if (low.y > trunkTop - 0.1F) depth = Math.max(depth, 2 * Math.min(middle - low.z, high.z - middle));
			}
			return new BodyShape(min, max, depth, footWidth, List.copyOf(trunk), Map.copyOf(joints));
		}

		private static void bounds(List<Vector3f> points, Vector3f min, Vector3f max) {
			min.set(Float.MAX_VALUE);
			max.set(-Float.MAX_VALUE);
			for (Vector3f point : points) {
				min.min(point);
				max.max(point);
			}
		}
	}
}
