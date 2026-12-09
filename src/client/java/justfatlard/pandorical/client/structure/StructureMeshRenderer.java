package justfatlard.pandorical.client.structure;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import justfatlard.pandorical.Pandorical;
import net.fabricmc.fabric.api.client.rendering.v1.FabricOrderedSubmitNodeCollector;
import net.fabricmc.fabric.api.client.rendering.v1.FeatureRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.SubmitRenderPhases;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.feature.FeatureFrameContext;
import net.minecraft.client.renderer.feature.FeatureRenderer;
import net.minecraft.client.renderer.feature.FeatureRendererType;
import net.minecraft.client.renderer.feature.submit.SubmitNode;
import net.minecraft.client.renderer.feature.submit.TranslucentSubmit;
import net.minecraft.client.renderer.oit.OitStage;
import net.minecraft.client.renderer.rendertype.PreparedRenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Draws baked structure meshes in the frame's solid pass: one draw per layer per structure, from
 * the mesh's own vertex buffer, under the structure's pose, with the moving-block render types'
 * pipelines, textures and lightmap, so a mesh looks as the same blocks drawn one by one did.
 *
 * <p>The block shader measures fog from {@code Position + ModelOffset}, before the model-view
 * turns it, so the pose is not all put in the model-view: that would measure fog from the
 * structure's origin. The model-view takes the view and the structure's turn, and the offset takes
 * where it stands from the camera, turned back into the structure's frame ({@link #transform}).
 * The mesh is baked scaled, so the fog's distance is the world's.
 *
 * <p>A feature renderer of its own, registered through Fabric's feature renderer registry, since
 * no vanilla submit draws a buffer already on the GPU. Submitted from
 * {@link StructureRenderer}'s collection of the frame's submits, into the solid phase.
 *
 * <p>If what was submitted is never drawn, frame after frame, something has replaced the frame's
 * feature pass: meshes are given up for the session and structures drawn block by block again.
 */
public final class StructureMeshRenderer implements FeatureRenderer<StructureMeshRenderer.Submit> {
	public static final FeatureRendererType<Submit> TYPE = FeatureRendererType.create("Pandorical structure mesh");

	/** Frames in a row whose meshes went undrawn before meshes are given up. */
	private static final int MISSES_ALLOWED = 30;

	private static boolean registered;
	private static boolean submitted;
	private static boolean executed;
	private static int misses;
	private static boolean givenUp;
	/** Every structure mesh drawn, counted, for the gametests. */
	private static long draws;

	/**
	 * One structure's mesh where the frame draws it: its origin from the camera, and its yaw in
	 * degrees, turned as {@code rotateDegrees(Axis.YP, -yaw)} turns the pose stack.
	 */
	public record Submit(StructureMesh mesh, Vector3f fromCamera, float yaw) implements SubmitNode {
		@Override
		public FeatureRendererType<Submit> featureType() {
			return TYPE;
		}
	}

	private static final Vector4f WHITE = new Vector4f(1.0F, 1.0F, 1.0F, 1.0F);

	private final List<List<GpuBufferSlice>> groups = new ArrayList<>();
	private @Nullable PreparedRenderType solid;
	private @Nullable PreparedRenderType cutout;

	/** At client init, before the game renderer is made: Fabric gives each feature dispatcher a renderer then. */
	static void register() {
		try {
			FeatureRendererRegistry.register(TYPE, StructureMeshRenderer::new);
			FeatureRendererRegistry.register(StructureTranslucentRenderer.TYPE, StructureTranslucentRenderer::new);
			registered = true;
		} catch (LinkageError e) {
			Pandorical.LOGGER.warn("[pandorical] Fabric API has no feature renderer registry here; structures are drawn block by block", e);
		}
	}

	/** Whether meshes can be drawn: registered, and not given up. */
	static boolean working() {
		return registered && !givenUp;
	}

	/** How many structure meshes have been drawn since the game started. */
	public static long draws() {
		return draws;
	}

	/** At the start of each collection of submits: judges whether the last frame's meshes were drawn. */
	static void beginFrame() {
		if (submitted && !executed) {
			if (++misses >= MISSES_ALLOWED && !givenUp) {
				givenUp = true;
				Pandorical.LOGGER.warn("[pandorical] structure meshes were submitted {} frames running and never drawn; "
					+ "something has replaced the frame's feature pass, so structures are drawn block by block from here", misses);
			}
		} else {
			// Drawn, or nothing to draw: only frames running that lost what they were given count.
			misses = 0;
		}
		submitted = false;
		executed = false;
	}

	/**
	 * The solid and cutout layers into the solid phase; the translucent quads into the sorted
	 * translucent phase ({@link StructureTranslucentRenderer}). The pose stack stands at the
	 * structure's origin, turned and not scaled, as the mesh is baked scaled.
	 */
	static void submit(SubmitNodeCollector collector, PoseStack poseStack, Vector3f fromCamera, float yaw, StructureMesh mesh) {
		FabricOrderedSubmitNodeCollector custom = (FabricOrderedSubmitNodeCollector) collector;
		if (mesh.solid != null || mesh.cutout != null) {
			custom.submitCustom(SubmitRenderPhases.SOLID, new Submit(mesh, fromCamera, yaw));
			submitted = true;
		}
		if (mesh.hasTranslucent()) {
			PoseStack.Pose pose = poseStack.last().copy();
			custom.submitCustom(SubmitRenderPhases.TRANSLUCENT_BLOCKS_AND_ITEMS, new StructureTranslucentRenderer.Submit(mesh, pose,
				TranslucentSubmit.computeDistanceToCameraSq(pose.pose(), mesh.translucentMiddle.x(), mesh.translucentMiddle.y(), mesh.translucentMiddle.z())));
		}
	}

	/**
	 * The model-view and model offset that put a mesh's vertices where the pose stack's
	 * {@code view · translate(fromCamera) · rotateY(-yaw)} would, with {@code vertex + offset}
	 * measuring the same distance from the camera as the vertex placed in the world: the offset is
	 * the camera-relative origin turned back by the structure's yaw, and a turn about the vertical
	 * keeps both the spherical and the cylindrical fog distance. Into {@code modelView} and
	 * {@code offset}.
	 */
	public static void transform(Matrix4f view, Vector3f fromCamera, float yaw, Matrix4f modelView, Vector3f offset) {
		float radians = (float) Math.toRadians(yaw);
		modelView.set(view).rotateY(-radians);
		offset.set(fromCamera).rotateY(radians);
	}

	@Override
	public void prepareGroup(FeatureFrameContext context, List<Submit> submits, boolean strictlyOrdered) {
		if (solid == null || cutout == null) {
			solid = RenderTypes.solidMovingBlock().prepare();
			cutout = RenderTypes.cutoutMovingBlock().prepare();
		}
		// The view as the moving-block render types take it when they prepare, now: the structure's
		// pose goes on top, where those types have it in every vertex instead.
		Matrix4f view = RenderSystem.getModelViewMatrixCopy();
		RenderSystem.AutoStorageIndexBuffer indices = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
		List<GpuBufferSlice> transforms = new ArrayList<>(submits.size());
		for (Submit submit : submits) {
			Matrix4f modelView = new Matrix4f();
			Vector3f offset = new Vector3f();
			transform(view, submit.fromCamera(), submit.yaw(), modelView, offset);
			transforms.add(RenderSystem.getDynamicUniforms().writeTransform(modelView, WHITE, offset, new Matrix4f()));
			StructureMesh mesh = submit.mesh();
			if (mesh.solid != null) indices.requestIndexCount(mesh.solid.indexCount());
			if (mesh.cutout != null) indices.requestIndexCount(mesh.cutout.indexCount());
		}
		groups.add(transforms);
	}

	@Override
	public void executeGroup(FeatureFrameContext context, @Nullable OitStage stage, RenderPass renderPass, int groupIndex,
			List<Submit> submits, boolean strictlyOrdered) {
		// The solid phase is drawn once, with no transparency stage; anything else is not ours to draw in.
		if (stage != null || solid == null || cutout == null || groupIndex >= groups.size()) return;
		executed = true;
		List<GpuBufferSlice> transforms = groups.get(groupIndex);
		for (int i = 0; i < submits.size(); i++) {
			StructureMesh mesh = submits.get(i).mesh();
			if (mesh.isClosed()) continue;
			draw(renderPass, solid, mesh.solid, transforms.get(i));
			draw(renderPass, cutout, mesh.cutout, transforms.get(i));
			draws++;
		}
	}

	/** As a prepared render type draws from the frame's shared buffer, but from the mesh's own. */
	private static void draw(RenderPass renderPass, PreparedRenderType type, StructureMesh.@Nullable Layer layer, GpuBufferSlice transform) {
		if (layer == null || layer.buffer().isClosed()) return;
		RenderSystem.AutoStorageIndexBuffer indices = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
		GpuBuffer indexBuffer = indices.getBuffer(layer.indexCount());
		renderPass.pushDebugGroup(() -> "Pandorical structure mesh: " + type.name());
		renderPass.setPipeline(RenderSystem.getCompiledPipeline(type.pipelineProvider().apply(null), renderPass.activeSubpass()));
		RenderSystem.bindDefaultUniforms(renderPass);
		renderPass.setUniform("DynamicTransforms", transform);
		for (PreparedRenderType.Texture texture : type.textures()) {
			renderPass.setUniform(texture.name(), texture.textureView(), texture.sampler());
		}
		renderPass.setVertexBuffer(0, layer.buffer().slice());
		renderPass.setIndexBuffer(indexBuffer, indices.type());
		renderPass.drawIndexed(layer.indexCount(), 1, 0, 0, 0);
		renderPass.popDebugGroup();
	}

	@Override
	public void finishExecute(FeatureFrameContext context) {
		groups.clear();
		solid = null;
		cutout = null;
	}
}
