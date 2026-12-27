package justfatlard.pandorical.client.structure;

import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.Direction;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

/**
 * One copy of a texture cut across several blocks instead of drawn whole on each: the blocks of a
 * build, at {@code span} to a side, textured as if they were one block carved to their shape, the
 * way vanilla cuts a slab or a stair from a full block's texture.
 *
 * <p>Only a quad that is a slice of its block takes it: flat on one axis, inside the block's own
 * shape, textured one pixel to a pixel of the block with the block's corner on a corner of the
 * sprite, and reaching across the whole block one way. That takes cube faces, slabs, stairs, panes
 * and carpets, and leaves the quads that are pictures of their own (a torch's crossed planes, a
 * flower, a fence post, a button) as they are.
 * The quad's own mapping is kept, turned and mirrored as it was, so a log on its side keeps its
 * grain.
 */
public final class TextureSpan {
	private TextureSpan() {}

	private static final float EPSILON = 1.0E-4F;

	/** What a block's quads must lie inside to be a slice of it; null for a block with no shape, none of whose quads are. */
	public static @Nullable AABB bounds(BlockState state) {
		VoxelShape shape = state.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
		return shape.isEmpty() ? null : shape.bounds().inflate(EPSILON);
	}

	/**
	 * This quad of the block at (x, y, z) in a build, textured as its part of one copy spanning
	 * {@code span} blocks to a side; the quad itself if it is not a slice of its block.
	 *
	 * @param within the block's {@link #bounds}
	 */
	public static BakedQuad project(BakedQuad quad, @Nullable AABB within, int x, int y, int z, int span) {
		if (span <= 1 || within == null) return quad;
		Vector3fc[] at = new Vector3fc[4];
		long[] uv = new long[4];
		for (int i = 0; i < 4; i++) {
			at[i] = quad.position(i);
			uv[i] = quad.packedUV(i);
		}
		long[] packed = cut(quad.direction(), at, uv, quad.materialInfo().sprite(), within, x, y, z, span);
		return packed == null ? quad : new BakedQuad(quad.position0(), quad.position1(), quad.position2(), quad.position3(),
			packed[0], packed[1], packed[2], packed[3], quad.direction(), quad.materialInfo());
	}

	/** The packed texture coordinates of a quad with these corners cut across the span; null for one that is not a slice of its block. */
	public static long @Nullable [] cut(Direction face, Vector3fc[] corners, long[] uvs, TextureAtlasSprite sprite, AABB within, int x, int y, int z, int span) {
		Direction.Axis normal = face.getAxis();
		// The two axes of the face, as (a, b), and which whole block of the span it is on along each.
		Direction.Axis axisA = normal == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X;
		Direction.Axis axisB = normal == Direction.Axis.Y ? Direction.Axis.Z : Direction.Axis.Y;
		int tileA = Math.floorMod(axisA.choose(x, y, z), span);
		int tileB = Math.floorMod(axisB.choose(x, y, z), span);

		float[] a = new float[4], b = new float[4], s = new float[4], t = new float[4];
		float u0 = sprite.getU0(), du = sprite.getU1() - u0, v0 = sprite.getV0(), dv = sprite.getV1() - v0;
		if (Math.abs(du) < EPSILON || Math.abs(dv) < EPSILON) return null;
		float depth = coordinate(corners[0], normal);
		for (int i = 0; i < 4; i++) {
			Vector3fc at = corners[i];
			if (Math.abs(coordinate(at, normal) - depth) > EPSILON) return null;
			if (!within.contains(at.x(), at.y(), at.z())) return null;
			a[i] = coordinate(at, axisA);
			b[i] = coordinate(at, axisB);
			long uv = uvs[i];
			s[i] = (UVPair.unpackU(uv) - u0) / du;
			t[i] = (UVPair.unpackV(uv) - v0) / dv;
		}
		if (!reachesAcross(a) && !reachesAcross(b)) return null;

		// The quad's mapping from the face to the sprite, (s, t) = origin + L (a, b), from three corners.
		float a1 = a[1] - a[0], b1 = b[1] - b[0], a2 = a[2] - a[0], b2 = b[2] - b[0];
		float det = a1 * b2 - a2 * b1;
		if (Math.abs(det) < EPSILON) return null;
		float s1 = s[1] - s[0], t1 = t[1] - t[0], s2 = s[2] - s[0], t2 = t[2] - t[0];
		float lsa = (s1 * b2 - s2 * b1) / det, lsb = (s2 * a1 - s1 * a2) / det;
		float lta = (t1 * b2 - t2 * b1) / det, ltb = (t2 * a1 - t1 * a2) / det;
		// One pixel of the sprite to one of the block, square to the face: a turn or a mirror, nothing stretched.
		if (!unitOrNone(lsa) || !unitOrNone(lsb) || !unitOrNone(lta) || !unitOrNone(ltb)) return null;
		if (Math.abs(Math.abs(lsa * ltb - lsb * lta) - 1) > 0.01F) return null;
		float originS = s[0] - lsa * a[0] - lsb * b[0];
		float originT = t[0] - lta * a[0] - ltb * b[0];
		// The block's corner on a corner of the sprite, so the whole face is the whole sprite.
		if (!corner(originS) || !corner(originT)) return null;
		// The fourth corner on the same mapping, so it is a rectangle mapped as one.
		if (Math.abs(originS + lsa * a[3] + lsb * b[3] - s[3]) > 0.01F || Math.abs(originT + lta * a[3] + ltb * b[3] - t[3]) > 0.01F) return null;

		long[] packed = new long[4];
		for (int i = 0; i < 4; i++) {
			float na = (tileA + a[i]) / span, nb = (tileB + b[i]) / span;
			float ns = originS + lsa * na + lsb * nb, nt = originT + lta * na + ltb * nb;
			packed[i] = UVPair.pack(u0 + ns * du, v0 + nt * dv);
		}
		return packed;
	}

	private static float coordinate(Vector3fc at, Direction.Axis axis) {
		return switch (axis) {
			case X -> at.x();
			case Y -> at.y();
			case Z -> at.z();
		};
	}

	/** Whether these corners run from one side of the block to the other. */
	private static boolean reachesAcross(float[] along) {
		float low = Math.min(Math.min(along[0], along[1]), Math.min(along[2], along[3]));
		float high = Math.max(Math.max(along[0], along[1]), Math.max(along[2], along[3]));
		return low < EPSILON && high > 1 - EPSILON;
	}

	private static boolean unitOrNone(float value) {
		float size = Math.abs(value);
		return size < 0.01F || Math.abs(size - 1) < 0.01F;
	}

	private static boolean corner(float value) {
		return Math.abs(value) < 0.01F || Math.abs(value - 1) < 0.01F;
	}
}
