package justfatlard.pandorical.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.QuadInstance;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.Direction;
import net.minecraft.util.ARGB;
import net.minecraft.world.level.CardinalLighting;

/**
 * The buffer a block display's block is written into, shading each vertex's colour as a placed
 * block's face pointing the same way would be shaded. See {@link PlacedShade}.
 *
 * <p>Every way the game and Fabric's renderer write a block model's quads ends in the whole-vertex
 * {@link #addVertex(float, float, float, int, float, float, int, int, float, float, float)}, with the
 * normal already turned by the pose, so that is where the shade goes on. A vertex written a piece at
 * a time is passed on as it comes: its normal arrives after its colour.
 */
public final class PlacedShadeConsumer implements VertexConsumer {
	private final VertexConsumer inner;
	private final CardinalLighting lighting;
	/** The direction the quad being written is shaded as whichever way it faces; null to shade it by its normal. */
	private Direction fixed;

	public PlacedShadeConsumer(VertexConsumer inner) {
		this.inner = inner;
		this.lighting = PlacedShade.lighting();
	}

	/** Shade what is written next as a face pointing this way, or by its own normal again if null. */
	public void fix(Direction direction) {
		this.fixed = direction;
	}

	@Override
	public void addVertex(float x, float y, float z, int color, float u, float v, int overlayCoords, int lightCoords,
			float nx, float ny, float nz) {
		int shade = fixed != null ? PlacedShade.fixed(lighting, fixed) : PlacedShade.facing(lighting, nx, ny, nz);
		inner.addVertex(x, y, z, ARGB.scaleRGB(color, shade), u, v, overlayCoords, lightCoords, nx, ny, nz);
	}

	@Override
	public void putBakedQuad(PoseStack.Pose pose, BakedQuad quad, QuadInstance instance) {
		Direction before = fixed;
		fixed = quad.materialInfo().shadeDirectionOverride();
		try {
			VertexConsumer.super.putBakedQuad(pose, quad, instance);
		} finally {
			fixed = before;
		}
	}

	@Override
	public void putBakedQuadWithGlint(PoseStack.Pose pose, BakedQuad quad, QuadInstance instance, PoseStack.Pose sheetedDecalPose) {
		Direction before = fixed;
		fixed = quad.materialInfo().shadeDirectionOverride();
		try {
			VertexConsumer.super.putBakedQuadWithGlint(pose, quad, instance, sheetedDecalPose);
		} finally {
			fixed = before;
		}
	}

	@Override
	public VertexConsumer addVertex(float x, float y, float z) {
		inner.addVertex(x, y, z);
		return this;
	}

	@Override
	public VertexConsumer setColor(int r, int g, int b, int a) {
		inner.setColor(r, g, b, a);
		return this;
	}

	@Override
	public VertexConsumer setColor(int color) {
		inner.setColor(color);
		return this;
	}

	@Override
	public VertexConsumer setUv(float u, float v) {
		inner.setUv(u, v);
		return this;
	}

	@Override
	public VertexConsumer setUv1(int u, int v) {
		inner.setUv1(u, v);
		return this;
	}

	@Override
	public VertexConsumer setUv2(int u, int v) {
		inner.setUv2(u, v);
		return this;
	}

	@Override
	public VertexConsumer setUv3(float u, float v) {
		inner.setUv3(u, v);
		return this;
	}

	@Override
	public VertexConsumer setNormal(float x, float y, float z) {
		inner.setNormal(x, y, z);
		return this;
	}

	@Override
	public VertexConsumer setLineWidth(float width) {
		inner.setLineWidth(width);
		return this;
	}
}
