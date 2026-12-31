package justfatlard.pandorical.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.monster.slime.SlimeModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.entity.state.SnowGolemRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** A level ring round the top of the head, or of the whole of a model without one. */
@Environment(EnvType.CLIENT)
public class HeadRingLayer<S extends LivingEntityRenderState, M extends EntityModel<? super S>> extends RenderLayer<S, M> {

	/** How far off the head it stands, in model pixels: clear of a sheep's wool, which stands off 0.6. */
	private static final float OFF = 0.7F;
	private static final float DEEP = 3F;
	private static final float SHEET_WIDTH = 64F, SHEET_HEIGHT = 8F;
	/** A head smaller than this has its ring drawn at half the size, so whole flowers still fit on a side. */
	private static final float SMALL = 12F;
	/** The most of the sheet one side may use, starting as far along as the last one does. */
	private static final float LONGEST = 40F;

	/** How far a carved pumpkin stands off the head of the snow golem wearing it, and a slime's jelly off the slime inside. */
	private static final float PUMPKIN = 1.3F, JELLY = 1F;

	/** The one box of a model the ring goes round, by where the model keeps it, and how it goes round. */
	public record Head(String path, int cube, Fit fit) {}

	/**
	 * How far the ring reaches, where its top is and how deep it hangs, with the model standing at rest and level.
	 *
	 * @param unit how big one pixel of the box's own is there
	 * @param home from there to the box's own part, which is what moves
	 */
	public record Fit(float x0, float x1, float z0, float z1, float top, float down, float texel, float unit, Matrix4f home) {}

	private static final Map<ModelPart, Head> HEADS = new WeakHashMap<>();

	public HeadRingLayer(RenderLayerParent<S, M> parent) {
		super(parent);
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, S state, float yRot, float xRot) {
		if (!(state instanceof HeadRingHolder holder)) return;
		Identifier texture = holder.pandorical$getHeadRing();
		if (texture == null || state.isInvisible) return;

		ModelPart root = getParentModel().root();
		Head head = headOf(root);
		if (head == null) return;
		float wider = covered(state);
		int overlay = LivingEntityRenderer.getOverlayCoords(state, 0F);
		root.visit(poseStack, (pose, path, index, cube) -> {
			if (index != head.cube() || !path.equals(head.path())) return;
			PoseStack at = new PoseStack();
			at.last().set(pose);
			collector.submitCustomGeometry(at, RenderTypes.entityCutout(texture), (drawn, buffer) -> ring(drawn, buffer, head.fit(), wider, light, overlay));
		});
	}

	/** What is drawn over the head in a layer of its own is in no box of the model, so it is known by name. */
	private float covered(S state) {
		if (state instanceof SnowGolemRenderState golem && !golem.headBlock.isEmpty()) return PUMPKIN;
		return getParentModel() instanceof SlimeModel ? JELLY : 0F;
	}

	/** Which box of this model is its head, or null for a model with no boxes at all. */
	public static Head headOf(ModelPart root) {
		return HEADS.computeIfAbsent(root, HeadRingLayer::find);
	}

	/** A box of the model standing at rest: its corners there, where up is less, and what puts it there. */
	private record Box(String path, int cube, float size, Vector3f[] corners, Matrix4f rest) {
		float top() {
			float top = corners[0].y;
			for (Vector3f corner : corners) top = Math.min(top, corner.y);
			return top;
		}
	}

	private static Head find(ModelPart root) {
		List<Box> head = new ArrayList<>(), all = new ArrayList<>();
		root.visit(new PoseStack(), (pose, path, index, cube) -> {
			Box box = atRest(root, path, index, cube);
			all.add(box);
			if ((path + "/").contains("/head/")) head.add(box);
		});
		List<Box> among = head.isEmpty() ? all : head;
		if (among.isEmpty()) return null;

		// A long neck can be bigger than the head on it, and an ear or a horn stands higher than either.
		float biggest = 0F;
		for (Box box : among) biggest = Math.max(biggest, box.size());
		Box highest = null;
		for (Box box : among) {
			if (box.size() >= biggest / 2F && (highest == null || box.top() < highest.top() - 0.01F)) highest = box;
		}
		return new Head(highest.path(), highest.cube(), fit(highest));
	}

	/** By the poses the model was made with: the ones it is in now are whatever its creature happens to be doing. */
	private static Box atRest(ModelPart root, String path, int index, ModelPart.Cube cube) {
		Matrix4f rest = new Matrix4f();
		ModelPart part = root;
		stand(rest, part.getInitialPose());
		for (String name : path.split("/")) {
			if (name.isEmpty()) continue;
			part = part.getChild(name);
			stand(rest, part.getInitialPose());
		}
		Vector3f[] corners = new Vector3f[8];
		for (int i = 0; i < 8; i++) {
			corners[i] = rest.transformPosition(new Vector3f((i & 1) == 0 ? cube.minX : cube.maxX,
				(i & 2) == 0 ? cube.minY : cube.maxY, (i & 4) == 0 ? cube.minZ : cube.maxZ));
		}
		float size = (cube.maxX - cube.minX) * (cube.maxY - cube.minY) * (cube.maxZ - cube.minZ);
		return new Box(path, index, size, corners, rest);
	}

	private static void stand(Matrix4f rest, PartPose pose) {
		rest.translate(pose.x(), pose.y(), pose.z())
			.rotate(new Quaternionf().rotationZYX(pose.zRot(), pose.yRot(), pose.xRot()))
			.scale(pose.xScale(), pose.yScale(), pose.zScale());
	}

	/**
	 * About the box's top where that is flat. Where a head slopes, as a horse's or a goat's does, level all the same: laid along the
	 * slope it would frame the face. It lies halfway from the crest to where the box is as deep as it gets, which is over the eyes.
	 */
	private static Fit fit(Box box) {
		float[] heights = new float[8];
		for (int i = 0; i < 8; i++) heights[i] = box.corners()[i].y;
		Arrays.sort(heights);
		float top = (heights[0] + heights[2]) / 2F, unit = box.rest().getScale(new Vector3f()).y;

		float[] small = around(box.corners(), heights[2], heights[2]);
		float wide = (small[1] - small[0]) / unit, thick = (small[3] - small[2]) / unit;
		float texel = Math.max(Math.min(wide, thick) < SMALL ? 0.5F : 1F, Math.max(wide, thick) / LONGEST) * unit;
		float down = Math.min(DEEP * texel, (heights[7] - heights[0]) / 2F);
		float[] round = around(box.corners(), top, top + down);
		return new Fit(round[0], round[1], round[2], round[3], top, down, texel, unit, box.rest().invert(new Matrix4f()));
	}

	/** How far the box reaches each way anywhere between two heights. */
	private static float[] around(Vector3f[] corners, float from, float to) {
		float[] reach = {Float.MAX_VALUE, -Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE};
		float near = 0.001F;
		for (int i = 0; i < 8; i++) {
			if (corners[i].y >= from - near && corners[i].y <= to + near) reach(reach, corners[i]);
			for (int bit = 1; bit < 8; bit <<= 1) {
				if ((i & bit) != 0) continue;
				Vector3f a = corners[i], b = corners[i | bit];
				for (float height : new float[] {from, to}) {
					if ((a.y < height) != (b.y < height)) reach(reach, new Vector3f(a).lerp(b, (height - a.y) / (b.y - a.y)));
				}
			}
		}
		return reach;
	}

	private static void reach(float[] reach, Vector3f at) {
		reach[0] = Math.min(reach[0], at.x);
		reach[1] = Math.max(reach[1], at.x);
		reach[2] = Math.min(reach[2], at.z);
		reach[3] = Math.max(reach[3], at.z);
	}

	private static void ring(PoseStack.Pose pose, VertexConsumer buffer, Fit fit, float wider, int light, int overlay) {
		float off = (OFF + wider) * fit.unit();
		float x0 = fit.x0() - off, x1 = fit.x1() + off, z0 = fit.z0() - off, z1 = fit.z1() + off, top = fit.top() - off;
		float in = Math.min(DEEP * fit.texel(), Math.min(x1 - x0, z1 - z0) / 2F);

		Side side = new Side(pose, buffer, light, overlay, fit.home(), fit.texel(), top, in, fit.down());
		side.draw(0, x0, z0, x1, z0, 0, -1);
		side.draw(1, x1, z0, x1, z1, 1, 0);
		side.draw(2, x1, z1, x0, z1, 0, 1);
		side.draw(3, x0, z1, x0, z0, -1, 0);
	}

	/** One edge of the head: what hangs down outside it, and what lies on top, mitred to meet its neighbours. */
	private record Side(PoseStack.Pose pose, VertexConsumer buffer, int light, int overlay, Matrix4f home, float texel, float top, float in, float down) {
		void draw(int which, float ax, float az, float bx, float bz, float outX, float outZ) {
			float length = Math.abs(bx - ax) + Math.abs(bz - az), along = in / texel;
			float from = which * 8F, to = from + length / texel;
			float stepX = Math.signum(bx - ax) * in, stepZ = Math.signum(bz - az) * in;

			corner(ax, top, az, from, 3F, outX, 0F, outZ);
			corner(ax, top + down, az, from, 3F + down / texel, outX, 0F, outZ);
			corner(bx, top + down, bz, to, 3F + down / texel, outX, 0F, outZ);
			corner(bx, top, bz, to, 3F, outX, 0F, outZ);

			corner(ax, top, az, from, 0F, 0F, -1F, 0F);
			corner(bx, top, bz, to, 0F, 0F, -1F, 0F);
			corner(bx - stepX - outX * in, top, bz - stepZ - outZ * in, to - along, along, 0F, -1F, 0F);
			corner(ax + stepX - outX * in, top, az + stepZ - outZ * in, from + along, along, 0F, -1F, 0F);
		}

		private void corner(float x, float y, float z, float u, float v, float nx, float ny, float nz) {
			Vector3f at = home.transformPosition(new Vector3f(x, y, z)).div(16F), out = home.transformDirection(new Vector3f(nx, ny, nz)).normalize();
			buffer.addVertex(pose, at.x, at.y, at.z).setColor(-1).setUv(u / SHEET_WIDTH, v / SHEET_HEIGHT)
				.setOverlay(overlay).setLight(light).setNormal(pose, out.x, out.y, out.z);
		}
	}
}
