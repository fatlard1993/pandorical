package justfatlard.pandorical.client.structure;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.QuadInstance;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import it.unimi.dsi.fastutil.floats.FloatArrayList;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntArrays;
import justfatlard.pandorical.client.contextmodel.ContextModels;
import justfatlard.pandorical.client.contextmodel.DrawnApart;
import justfatlard.pandorical.client.contextmodel.Frost;
import justfatlard.pandorical.client.item.CellsItemRenderer;
import justfatlard.pandorical.client.structure.StructureManager.ClientStructure;
import justfatlard.pandorical.client.structure.StructureManager.RelPosKey;
import justfatlard.pandorical.client.structure.StructureManager.StructurePoseSnapshot;
import net.minecraft.util.RandomSource;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockColors;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.BlockQuadOutput;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One structure's blocks baked once into vertex buffers, and drawn every frame under the
 * structure's pose with no work per block: the solid and cutout layers stand in GPU buffers that
 * {@link StructureMeshRenderer} draws, and the translucent quads, which have to be sorted against
 * the camera every frame, are kept here and handed to the frame's sorted translucent phase, lit
 * and tinted, back to front ({@link StructureTranslucentRenderer}).
 *
 * <p>Baked in the structure's own coordinates, scaled as it is drawn (so the fog, measured from
 * the vertices, is measured in blocks of the world), with its own blocks as neighbours
 * ({@link StructureMeshView}): a face between two of its blocks is culled as in a chunk, ambient
 * occlusion and context models see the blocks around them, and a block's random model and offset
 * hold still while it sails. A block drawn as a build is baked as its cells, lit where the block
 * stands, as {@link StructureRenderer} draws them.
 *
 * <p>A structure drawn smaller than the world's blocks, standing still, takes the soft shadow of the
 * blocks round it as well ({@link WorldShade}), and is baked again when they change.
 *
 * <p>Light and biome tint are what they were where each block stood as it was baked, with the
 * light the structure carries held steady ({@link CarriedLight}); {@link StructureMeshes} bakes
 * again when the light from outside changes ({@link #lightNow}).
 *
 * <p>Holds GPU memory until {@link #close}d: whoever replaces or forgets a mesh closes it.
 */
public final class StructureMesh implements AutoCloseable {
	/** Quads to begin with per layer; the builder grows past it. */
	private static final int INITIAL_BYTES = 64 * 1024;

	/** How the world's light where a mesh stands compares with what it was baked with. */
	enum Light {
		/** As baked. */
		HOLDS,
		/** A level off somewhere: worth a bake now and then, not every time it happens. */
		DRIFTED,
		/** Two levels or more off somewhere: a light from outside came or went. */
		CHANGED
	}

	/** What a mesh was baked from; any change bakes it again. */
	record Key(int revision, float scale, int textureSpan, ClientLevel level, BlockStateModelSet models, boolean ambientOcclusion, boolean cutoutLeaves) {
		static Key of(ClientStructure structure, ClientLevel level) {
			Minecraft mc = Minecraft.getInstance();
			return new Key(structure.revision(), structure.scale, structure.textureSpan, level, mc.getModelManager().getBlockStateModelSet(),
				mc.options.ambientOcclusion().get(), mc.options.cutoutLeaves().get());
		}
	}

	/** One layer's vertices on the GPU, quads drawn through the shared sequential index buffer. */
	record Layer(GpuBuffer buffer, int vertices) {
		int quads() {
			return vertices / 4;
		}

		int indexCount() {
			return vertices / 4 * 6;
		}
	}

	final Key key;
	final @Nullable Layer solid;
	final @Nullable Layer cutout;
	/** Per translucent vertex: x, y, z, u, v in the structure's coordinates, scaled. */
	private final float[] translucentPlace;
	/** Per translucent vertex: colour, then packed light. */
	private final int[] translucentShade;
	private final int translucentVertices;
	/** The middle of the translucent quads, by which the frame orders them against other translucent things. */
	final Vector3f translucentMiddle;
	/**
	 * Where light is read for each drawn block, x y z in turn, relative: the open cell beside it a
	 * face is lit from, or its own for one with none. And the light read there as it was baked.
	 */
	private final int[] litAt;
	private final int[] litWith;
	/**
	 * Which of {@link #litAt} to read while the structure stands where it was baked: one for each
	 * cell of the world and what the structure's own lamps give there, as the rest of its blocks in
	 * that cell read the same. A build of thousands of blocks stands in a few cells.
	 */
	private final int[] apart;
	private final StructurePoseSnapshot bakedAt;
	private final CarriedLight carried;
	/** Where biomes were read, relative, and what they were; empty for a structure with nothing tinted or frosted by them. */
	private final int[] biomeAt;
	private final List<Holder<Biome>> biomes;
	private final int vertexSize;
	/** What the world's blocks cast on it; null for one that takes nothing from them. */
	private final @Nullable WorldShade shade;

	/** The tick it was baked, and the tick its light was last compared with the world's. */
	final int bakedTick;
	int checkedTick;
	/** What the last comparison found; baked again once {@link StructureMeshes} allows. */
	Light light = Light.HOLDS;
	private boolean closed;

	private StructureMesh(Key key, @Nullable Layer solid, @Nullable Layer cutout, float[] translucentPlace, int[] translucentShade,
			int[] litAt, int[] litWith, int[] apart, StructurePoseSnapshot bakedAt, CarriedLight carried, int[] biomeAt, List<Holder<Biome>> biomes, int vertexSize, @Nullable WorldShade shade, int tick) {
		this.key = key;
		this.solid = solid;
		this.cutout = cutout;
		this.translucentPlace = translucentPlace;
		this.translucentShade = translucentShade;
		this.translucentVertices = translucentShade.length / 2;
		this.translucentMiddle = middle(translucentPlace);
		this.litAt = litAt;
		this.litWith = litWith;
		this.apart = apart;
		this.bakedAt = bakedAt;
		this.carried = carried;
		this.biomeAt = biomeAt;
		this.biomes = biomes;
		this.vertexSize = vertexSize;
		this.shade = shade;
		this.bakedTick = tick;
		this.checkedTick = tick;
	}

	private static Vector3f middle(float[] place) {
		int vertices = place.length / 5;
		if (vertices == 0) return new Vector3f();
		float x = 0, y = 0, z = 0;
		for (int i = 0; i < place.length; i += 5) {
			x += place[i];
			y += place[i + 1];
			z += place[i + 2];
		}
		return new Vector3f(x / vertices, y / vertices, z / vertices);
	}

	/** A cell of the world, and what the structure's own lamps give the block of it standing there. */
	private record LitCell(long cell, int carried) {}

	/** How many places its light is read at while it stands where it was baked. */
	public int lightReads() {
		return apart.length;
	}

	/** Quads in the solid layer. */
	public int solidQuads() {
		return solid == null ? 0 : solid.quads();
	}

	/** Quads in the cutout layer. */
	public int cutoutQuads() {
		return cutout == null ? 0 : cutout.quads();
	}

	/** Quads drawn each frame through the translucent pass. */
	public int translucentQuads() {
		return translucentVertices / 4;
	}

	/** What the mesh holds on the GPU, in bytes; the translucent quads are on the heap. */
	public long gpuBytes() {
		return ((long) solidQuads() + cutoutQuads()) * 4L * vertexSize;
	}

	public boolean isClosed() {
		return closed;
	}

	boolean hasTranslucent() {
		return translucentVertices > 0;
	}

	/**
	 * Hands the translucent quads over under this pose (camera-relative, turned, not scaled: they
	 * are baked scaled), farthest from the camera first, so glass behind glass blends over it.
	 */
	void emitTranslucent(PoseStack.Pose pose, VertexConsumer buffer) {
		Matrix4f matrix = pose.pose();
		int quads = translucentVertices / 4;
		float[] distance = new float[quads];
		Vector3f at = new Vector3f();
		for (int q = 0; q < quads; q++) {
			float x = 0, y = 0, z = 0;
			for (int v = q * 4; v < q * 4 + 4; v++) {
				x += translucentPlace[v * 5];
				y += translucentPlace[v * 5 + 1];
				z += translucentPlace[v * 5 + 2];
			}
			distance[q] = matrix.transformPosition(x / 4, y / 4, z / 4, at).lengthSquared();
		}
		int[] order = new int[quads];
		for (int q = 0; q < quads; q++) order[q] = q;
		IntArrays.quickSort(order, (a, b) -> Float.compare(distance[b], distance[a]));
		for (int q : order) {
			for (int i = q * 4; i < q * 4 + 4; i++) {
				int p = i * 5, s = i * 2;
				matrix.transformPosition(translucentPlace[p], translucentPlace[p + 1], translucentPlace[p + 2], at);
				buffer.addVertex(at.x(), at.y(), at.z(), translucentShade[s], translucentPlace[p + 3], translucentPlace[p + 4],
					OverlayTexture.NO_OVERLAY, translucentShade[s + 1], 0.0F, 1.0F, 0.0F);
			}
		}
	}

	/**
	 * How the light, and the biome, where its blocks stand now compare with what it was baked with.
	 * One light read per drawn block, or where it still stands as baked one for each of {@link #apart}, through the same lookup the block renderer and dynamic lights
	 * use, with the carried light held steady as the bake holds it.
	 */
	Light lightNow(ClientStructure structure, ClientLevel level) {
		if (shade == null ? shadedByWorld(structure, key) : !shade.at(structure.thisTick()) || !shade.holds()) return Light.CHANGED;
		StructurePoseSnapshot pose = structure.thisTick();
		double yaw = Math.toRadians(pose.yaw());
		double cos = Math.cos(yaw), sin = Math.sin(yaw);
		float scale = structure.scale;
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int i = 0; i < biomes.size(); i++) {
			StructureRenderer.worldBlockPos(pose, biomeAt[i * 3], biomeAt[i * 3 + 1], biomeAt[i * 3 + 2], cos, sin, scale, at);
			if (!level.getBiome(at).equals(biomes.get(i))) return Light.CHANGED;
		}
		Light found = Light.HOLDS;
		boolean still = pose.equals(bakedAt);
		int reads = still ? apart.length : litWith.length;
		for (int r = 0; r < reads; r++) {
			int i = still ? apart[r] : r;
			int x = litAt[i * 3], y = litAt[i * 3 + 1], z = litAt[i * 3 + 2];
			StructureRenderer.worldBlockPos(pose, x, y, z, cos, sin, scale, at);
			int now = lightAt(level, at, carried, x, y, z), then = litWith[i];
			int off = Math.max(Math.abs(LightCoordsUtil.block(now) - LightCoordsUtil.block(then)),
				Math.abs(LightCoordsUtil.sky(now) - LightCoordsUtil.sky(then)));
			if (off >= 2) return Light.CHANGED;
			if (off == 1) found = Light.DRIFTED;
		}
		return found;
	}

	/** Whether the world's blocks cast their soft shadow on it: smooth lighting on, drawn small, and standing still. */
	private static boolean shadedByWorld(ClientStructure structure, Key key) {
		return key.ambientOcclusion() && key.scale() < 1.0F && structure.lastTick().equals(structure.thisTick());
	}

	/**
	 * The light at a world position as a mesh takes it for the relative position standing there:
	 * the world's, with block light near its lamps held to what they carry, and any dynamic light,
	 * which the light hook adds here as it does in the bake.
	 */
	private static int lightAt(ClientLevel level, BlockPos at, CarriedLight carried, int x, int y, int z) {
		LightCoordsUtil.BrightnessGetter steady = (world, pos) -> LightCoordsUtil.pack(
			carried.masked(world.getBrightness(LightLayer.BLOCK, pos), x, y, z), world.getBrightness(LightLayer.SKY, pos));
		return LightCoordsUtil.getLightCoords(steady, level, Blocks.AIR.defaultBlockState(), at);
	}

	/** Frees the GPU buffers. Safe to call twice, and from off the render thread, which defers it there. */
	@Override
	public void close() {
		if (closed) return;
		if (!RenderSystem.isOnRenderThread()) {
			Minecraft.getInstance().execute(this::close);
			return;
		}
		closed = true;
		if (solid != null) solid.buffer().close();
		if (cutout != null) cutout.buffer().close();
	}

	/**
	 * Bakes the structure as it stands at its newest drawn pose. On the render thread; reads the
	 * world's light and biomes, and uploads to the GPU. Throws whatever a block's model throws,
	 * having freed anything it made.
	 */
	static StructureMesh bake(ClientStructure structure, ClientLevel level, Key key, int tick) {
		RenderSystem.assertOnRenderThread();
		Minecraft mc = Minecraft.getInstance();
		StructurePoseSnapshot pose = structure.thisTick();
		double yaw = Math.toRadians(pose.yaw());
		double cos = Math.cos(yaw), sin = Math.sin(yaw);
		float scale = key.scale();
		Map<RelPosKey, BlockState> blocks = structure.blocks;
		Map<RelPosKey, StructureDrawing> drawings = structure.drawings;
		CarriedLight carried = CarriedLight.of(blocks, scale);

		StructureMeshView view = new StructureMeshView(blocks, drawings, level, pose, cos, sin, scale, carried);
		BlockColors colors = new WorldTints(mc.getBlockColors(), view);
		// Blocks are culled against the blocks beside them aboard; the cells of a build against nothing,
		// as each is drawn alone, the way StructureRenderer draws them.
		ModelBlockRenderer blockRenderer = new ModelBlockRenderer(key.ambientOcclusion(), true, colors);
		ModelBlockRenderer cellRenderer = new ModelBlockRenderer(key.ambientOcclusion(), false, colors);
		BlockStateModelSet models = key.models();
		WorldShade shade = shadedByWorld(structure, key) ? new WorldShade(level, pose) : null;
		Map<BlockStateModel, Boolean> smooth = new IdentityHashMap<>();

		Layer solidLayer = null, cutoutLayer = null;
		try (ByteBufferBuilder solidBytes = new ByteBufferBuilder(INITIAL_BYTES);
			 ByteBufferBuilder cutoutBytes = new ByteBufferBuilder(INITIAL_BYTES)) {
			Sink sink = new Sink(
				new BufferBuilder(solidBytes, PrimitiveTopology.QUADS, RenderTypes.solidMovingBlock().format()),
				new BufferBuilder(cutoutBytes, PrimitiveTopology.QUADS, RenderTypes.cutoutMovingBlock().format()),
				scale, key.textureSpan(), shade);
			IntArrayList litAt = new IntArrayList();
			IntArrayList litWith = new IntArrayList();
			IntArrayList apart = new IntArrayList();
			Set<LitCell> cells = new HashSet<>();
			BlockPos.MutableBlockPos world = new BlockPos.MutableBlockPos();
			boolean frosts = false;
			int x0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE, y0 = 0, y1 = 0;

			for (Map.Entry<RelPosKey, BlockState> entry : blocks.entrySet()) {
				BlockState state = entry.getValue();
				if (state.isAir()) continue;
				RelPosKey rel = entry.getKey();
				StructureDrawing drawing = drawings.isEmpty() ? null : drawings.get(rel);
				int before = sink.quads;
				if (drawing != null) {
					if (drawing.showing().isEmpty()) continue;
					StructureRenderer.worldBlockPos(pose, rel.x(), rel.y(), rel.z(), cos, sin, scale, world);
					bakeCells(sink, cellRenderer, models, level, rel, drawing, world.immutable(), key.cutoutLeaves());
				} else {
					if (StructureRenderer.DrawList.walledIn(blocks, drawings, rel, state)) continue;
					BlockPos at = new BlockPos(rel.x(), rel.y(), rel.z());
					frosts |= scale >= 1.0F && Frost.canCover(state.getBlock());
					sink.block(state, ModelBlockRenderer.forceOpaque(key.cutoutLeaves(), state));
					BlockStateModel model = ContextModels.resolve(models.get(state), state, view, at);
					sink.shaded = shade != null && state.getLightEmission() == 0 && smooth.computeIfAbsent(model, StructureMesh::takesSmoothLight);
					blockRenderer.tesselateBlock(sink, rel.x(), rel.y(), rel.z(), view, at, state, model, state.getSeed(at));
				}
				if (sink.quads == before) continue;
				if (x0 == Integer.MAX_VALUE) { y0 = rel.y(); y1 = rel.y(); }
				x0 = Math.min(x0, rel.x()); x1 = Math.max(x1, rel.x());
				z0 = Math.min(z0, rel.z()); z1 = Math.max(z1, rel.z());
				y0 = Math.min(y0, rel.y()); y1 = Math.max(y1, rel.y());
				// A face is lit from the open cell beside it, so read light there: a hull's own cell may be
				// in the ground of a beach, always dark, while the water beside it is lit.
				RelPosKey read = drawing != null ? rel : openBeside(blocks, drawings, rel);
				StructureRenderer.worldBlockPos(pose, read.x(), read.y(), read.z(), cos, sin, scale, world);
				if (cells.add(new LitCell(world.asLong(), carried.alike(read.x(), read.y(), read.z())))) apart.add(litWith.size());
				litAt.add(read.x());
				litAt.add(read.y());
				litAt.add(read.z());
				litWith.add(lightAt(level, world, carried, read.x(), read.y(), read.z()));
			}

			// Biomes at the corners and middle of what is drawn, only where something is tinted or frosted by them.
			IntArrayList biomeAt = new IntArrayList();
			List<Holder<Biome>> biomes = new ArrayList<>();
			if ((sink.tinted || frosts) && x0 != Integer.MAX_VALUE) {
				int midY = (y0 + y1) / 2;
				int[][] spots = {{x0, z0}, {x1, z0}, {x0, z1}, {x1, z1}, {(x0 + x1) / 2, (z0 + z1) / 2}};
				for (int[] spot : spots) {
					StructureRenderer.worldBlockPos(pose, spot[0], midY, spot[1], cos, sin, scale, world);
					biomeAt.add(spot[0]);
					biomeAt.add(midY);
					biomeAt.add(spot[1]);
					biomes.add(level.getBiome(world));
				}
			}

			solidLayer = upload(sink.solid, "Pandorical structure mesh (solid)");
			cutoutLayer = upload(sink.cutout, "Pandorical structure mesh (cutout)");
			return new StructureMesh(key, solidLayer, cutoutLayer, sink.translucent.place.toFloatArray(),
				sink.translucent.shade.toIntArray(), litAt.toIntArray(), litWith.toIntArray(), apart.toIntArray(), pose, carried,
				biomeAt.toIntArray(), List.copyOf(biomes), RenderTypes.solidMovingBlock().format().getVertexSize(), shade, tick);
		} catch (RuntimeException | Error e) {
			if (solidLayer != null) solidLayer.buffer().close();
			if (cutoutLayer != null) cutoutLayer.buffer().close();
			throw e;
		}
	}

	/** Whether the game shades a block of this model smoothly; a flower or a torch it does not. */
	private static boolean takesSmoothLight(BlockStateModel model) {
		List<BlockStateModelPart> parts = new ArrayList<>();
		model.collectParts(RandomSource.create(0L), parts);
		return !parts.isEmpty() && parts.getFirst().useAmbientOcclusion();
	}

	private static final Direction[] OPEN_FIRST = {Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST, Direction.DOWN};

	/** The first cell beside this block that a face of it shows to, up first; its own if it has none. */
	private static RelPosKey openBeside(Map<RelPosKey, BlockState> blocks, Map<RelPosKey, StructureDrawing> drawings, RelPosKey rel) {
		for (Direction side : OPEN_FIRST) {
			RelPosKey next = new RelPosKey(rel.x() + side.getStepX(), rel.y() + side.getStepY(), rel.z() + side.getStepZ());
			BlockState there = blocks.get(next);
			if (there == null || !there.isSolidRender() || drawings.containsKey(next)) return next;
		}
		return rel;
	}

	/**
	 * A block drawn as a build: each showing cell at 1/n of the block, lit and tinted where the
	 * block stands in the world, as {@link StructureRenderer} draws it block by block, its textures
	 * cut across the drawing's own span.
	 */
	private static void bakeCells(Sink sink, ModelBlockRenderer renderer, BlockStateModelSet models, ClientLevel level,
			RelPosKey rel, StructureDrawing drawing, BlockPos world, boolean cutoutLeaves) {
		DrawnApart alone = new DrawnApart(drawing.neighbours());
		alone.blockPos = world;
		alone.biome = level.getBiome(world);
		alone.cardinalLighting = level.cardinalLighting();
		alone.lightEngine = level.getLightEngine();
		float cell = 1.0F / drawing.n();
		PoseStack poseStack = new PoseStack();
		for (CellsItemRenderer.Cell at : drawing.showing()) {
			BlockState state = at.state();
			alone.blockState = state;
			alone.at = new BlockPos(at.x(), at.y(), at.z());
			poseStack.setIdentity();
			poseStack.translate(rel.x(), rel.y() + drawing.lift(), rel.z());
			poseStack.scale(cell, cell, cell);
			poseStack.translate(at.x(), at.y(), at.z());
			sink.cell(poseStack, ModelBlockRenderer.forceOpaque(cutoutLeaves, state), state, at, drawing.textureSpan());
			BlockPos seed = new BlockPos(rel.x() * 16 + at.x(), rel.y() * 16 + at.y(), rel.z() * 16 + at.z());
			renderer.tesselateBlock(sink, 0.0F, 0.0F, 0.0F, alone, world, state,
				ContextModels.resolve(models.get(state), state, alone, world), state.getSeed(seed));
		}
	}

	private static @Nullable Layer upload(BufferBuilder builder, String label) {
		try (MeshData mesh = builder.build()) {
			if (mesh == null) return null;
			GpuBuffer buffer = RenderSystem.getDevice().createBuffer(() -> label, GpuBuffer.USAGE_VERTEX, mesh.vertexBuffer());
			return new Layer(buffer, mesh.drawState().vertexCount());
		}
	}

	/**
	 * Where the block renderer's quads go, by the layer each quad asks for, as the moving-block
	 * renderer sorts them: a block's quads at a translation, a cell's under its own pose, and all of
	 * them scaled as the structure is drawn.
	 */
	private static final class Sink implements BlockQuadOutput {
		final BufferBuilder solid;
		final BufferBuilder cutout;
		private final VertexConsumer solidCorners, cutoutCorners;
		final Translucent translucent = new Translucent();
		private final float scale;
		/** How many blocks one copy of a texture spans; 1 leaves every quad as it is. */
		private final int textureSpan;
		/** For a cell's quads: the cell's place in its drawing's grid, and how many cells of it one copy of a texture spans. */
		private int cellX, cellY, cellZ, cellSpan = 1;
		int quads;
		/** Whether any quad takes a tint, so the biome under the structure matters to it. */
		boolean tinted;
		private boolean opaque;
		private PoseStack.@Nullable Pose cellPose;
		/** The shape of the block whose quads are coming, which a quad must lie in to take the texture span. */
		private net.minecraft.world.phys.@Nullable AABB within;
		private final PoseStack placed = new PoseStack();

		private final @Nullable WorldShade shade;
		/** Whether the block whose quads are coming takes the world's soft shadow. */
		boolean shaded;
		private final float[] corners = new float[12];
		private final float[] kept = new float[4];
		private final Vector3f corner = new Vector3f();

		Sink(BufferBuilder solid, BufferBuilder cutout, float scale, int textureSpan, @Nullable WorldShade shade) {
			this.solid = solid;
			this.cutout = cutout;
			this.solidCorners = new Corners(solid);
			this.cutoutCorners = new Corners(cutout);
			this.scale = scale;
			this.textureSpan = textureSpan;
			this.shade = shade;
		}

		void block(BlockState state, boolean forceOpaque) {
			this.opaque = forceOpaque;
			this.cellPose = null;
			this.within = textureSpan > 1 ? TextureSpan.bounds(state) : null;
		}

		/** A cell of a drawing, at {@code at} in the drawing's own grid: its textures span the drawing's span, not the structure's. */
		void cell(PoseStack pose, boolean forceOpaque, BlockState state, CellsItemRenderer.Cell at, int span) {
			this.opaque = forceOpaque;
			this.cellPose = pose.last();
			this.shaded = false;
			this.cellX = at.x();
			this.cellY = at.y();
			this.cellZ = at.z();
			this.cellSpan = span;
			this.within = span > 1 ? TextureSpan.bounds(state) : null;
		}

		@Override
		public void put(float x, float y, float z, BakedQuad quad, QuadInstance instance) {
			ChunkSectionLayer layer = opaque ? ChunkSectionLayer.SOLID : quad.materialInfo().layer();
			VertexConsumer into = switch (layer) {
				case SOLID -> solidCorners;
				case CUTOUT -> cutoutCorners;
				case TRANSLUCENT -> translucent;
			};
			quads++;
			if (quad.materialInfo().isTinted()) tinted = true;
			// A block's quads arrive at its whole-number place; a cell's at nought, under its own pose, so
			// a cell is cut by its place in its drawing, across the drawing's span.
			if (cellPose == null) {
				if (textureSpan > 1) quad = TextureSpan.project(quad, within, Math.round(x), Math.round(y), Math.round(z), textureSpan);
			} else if (cellSpan > 1) {
				quad = TextureSpan.project(quad, within, cellX, cellY, cellZ, cellSpan);
			}
			placed.setIdentity();
			if (scale != 1.0F) placed.scale(scale, scale, scale);
			if (cellPose != null) placed.mulPose(cellPose.pose());
			placed.translate(x, y, z);
			// The lighter sets every vertex's brightness afresh for each quad, so this one's may be changed.
			if (shaded) {
				for (int i = 0; i < 4; i++) {
					placed.last().pose().transformPosition(quad.position(i), corner);
					corners[i * 3] = corner.x();
					corners[i * 3 + 1] = corner.y();
					corners[i * 3 + 2] = corner.z();
				}
				shade.at(corners, quad.direction(), kept);
				for (int i = 0; i < 4; i++) instance.setBrightness(i, (short) (instance.getBrightness(i) * kept[i]));
			}
			into.putBakedQuad(placed.last(), quad, instance);
		}
	}

	/** Sodium's own way of writing a whole quad into a buffer drops each corner's brightness, so a corner is written at a time. */
	private static final class Corners extends WholeVertices {
		private final BufferBuilder into;

		Corners(BufferBuilder into) {
			this.into = into;
		}

		@Override
		public void addVertex(float x, float y, float z, int color, float u, float v, int overlayCoords, int lightCoords,
				float nx, float ny, float nz) {
			into.addVertex(x, y, z, color, u, v, overlayCoords, lightCoords, nx, ny, nz);
		}
	}

	/** Keeps translucent vertices to be handed over every frame; the block format carries no normal. */
	private static final class Translucent extends WholeVertices {
		final FloatArrayList place = new FloatArrayList();
		final IntArrayList shade = new IntArrayList();

		@Override
		public void addVertex(float x, float y, float z, int color, float u, float v, int overlayCoords, int lightCoords,
				float nx, float ny, float nz) {
			place.add(x);
			place.add(y);
			place.add(z);
			place.add(u);
			place.add(v);
			shade.add(color);
			shade.add(lightCoords);
		}
	}

	/** Takes only the whole-vertex call, the one putBakedQuad makes. */
	private abstract static class WholeVertices implements VertexConsumer {
		@Override
		public VertexConsumer addVertex(float x, float y, float z) {
			throw new UnsupportedOperationException("whole vertices only");
		}

		@Override
		public VertexConsumer setColor(int r, int g, int b, int a) {
			return this;
		}

		@Override
		public VertexConsumer setColor(int color) {
			return this;
		}

		@Override
		public VertexConsumer setUv(float u, float v) {
			return this;
		}

		@Override
		public VertexConsumer setUv1(int u, int v) {
			return this;
		}

		@Override
		public VertexConsumer setUv2(int u, int v) {
			return this;
		}

		@Override
		public VertexConsumer setUv3(float u, float v) {
			return this;
		}

		@Override
		public VertexConsumer setNormal(float x, float y, float z) {
			return this;
		}

		@Override
		public VertexConsumer setLineWidth(float width) {
			return this;
		}
	}
}
