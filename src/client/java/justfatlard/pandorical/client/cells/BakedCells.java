package justfatlard.pandorical.client.cells;

import justfatlard.pandorical.client.structure.TextureSpan;
import justfatlard.pandorical.protocol.CellDesignsS2C;
import net.fabricmc.fabric.api.client.renderer.v1.Renderer;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.Mesh;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.MutableMesh;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.MutableQuadView;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadAtlas;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.fabric.api.client.renderer.v1.render.AltModelBlockRenderer;
import net.fabricmc.fabric.api.client.renderer.v1.sprite.SpriteFinder;
import net.fabricmc.fabric.api.util.TriState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockColors;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.data.AtlasIds;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.ARGB;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.joml.Vector3fc;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * One build, turned and raised, as quads ready for a chunk's mesh: its hidden faces gone and its
 * cells joined as they would be at full size, by the renderer that draws the world. Its cells cast
 * no shade on each other, as the parts of a stair or a fence cast none. What is left to the chunk is what the world does to it: light, shade, and biome.
 */
final class BakedCells {
	/** A colour some of the quads take where they stand: a block state's, by tint index, or {@link #WATER}. */
	private record Tint(BlockState state, int index) {
		static final Tint WATER = new Tint(Blocks.WATER.defaultBlockState(), -1);

		int colour(BlockColors colors, BlockAndTintGetter level, BlockPos pos) {
			if (this == WATER) return ARGB.opaque(BiomeColors.getAverageWaterColor(level, pos));
			BlockTintSource source = colors.getTintSource(state, index);
			return source == null ? -1 : source.colorInWorld(state, level, pos);
		}
	}

	private final Mesh plain;
	private final Mesh tinted;
	/** What a tinted quad's tag less one names. */
	private final List<Tint> tints;

	private BakedCells(Mesh plain, Mesh tinted, List<Tint> tints) {
		this.plain = plain;
		this.tinted = tinted;
		this.tints = tints;
	}

	int quads() {
		return plain.size() + tinted.size();
	}

	void emit(QuadEmitter emitter, BlockAndTintGetter level, BlockPos pos) {
		plain.outputTo(emitter);
		if (tints.isEmpty()) return;
		int[] colours = new int[tints.size()];
		BlockColors colors = Minecraft.getInstance().getBlockColors();
		for (int i = 0; i < colours.length; i++) colours[i] = tints.get(i).colour(colors, level, pos);
		emitter.pushTransform(quad -> {
			quad.multiplyColor(colours[quad.tag() - 1]);
			return true;
		});
		try {
			tinted.outputTo(emitter);
		} finally {
			emitter.popTransform();
		}
	}

	/** Every tint white: a colour is the world's to give, at each copy. */
	private static final class NoTints extends BlockColors {
		private static final List<BlockTintSource> NONE = Collections.nCopies(16, null);

		@Override
		public List<BlockTintSource> getTintSources(BlockState state) {
			return NONE;
		}
	}

	private static final BlockColors NO_TINTS = new NoTints();
	private static final float EDGE = 1.0E-4F;

	/** Off the client's thread: reads the models, and nothing of any world. */
	static BakedCells bake(CellDesignsS2C.Design design, float lift, int turns, int textureSpan, BlockStateModelSet models) {
		int n = design.n(), height = design.height();
		BlockState[] grid = grid(design, turns);
		CellsView view = new CellsView(grid, n, height);
		Renderer renderer = Renderer.get();
		AltModelBlockRenderer blocks = renderer.altModelBlockRenderer(false, true, NO_TINTS);
		MutableMesh one = renderer.mutableMesh(), plain = renderer.mutableMesh(), tinted = renderer.mutableMesh();
		List<Tint> tints = new ArrayList<>();
		float cell = 1.0F / n;
		SpriteFinder sprites = textureSpan > 1 ? Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS).spriteFinder() : null;
		for (int y = 0; y < height; y++) for (int z = 0; z < n; z++) for (int x = 0; x < n; x++) {
			BlockState state = view.at(x, y, z);
			if (state.isAir()) continue;
			BlockPos at = new BlockPos(x, y, z);
			one.clear();
			// A build of one cell is a block standing in its own middle, as a display of it does, not scattered as in a field.
			Vec3 scattered = n == 1 ? state.getOffset(at) : Vec3.ZERO;
			blocks.tesselateBlock(one.emitter(), x - (float) scattered.x, y - (float) scattered.y, z - (float) scattered.z, view, at, state, models.get(state), state.getSeed(at));
			TriState byDefault = TriState.of(state.getLightEmission() == 0);
			AABB within = textureSpan > 1 ? TextureSpan.bounds(state) : null;
			one.forEachMutable(quad -> {
				if (within != null) span(quad, within, at, textureSpan, sprites);
				for (int i = 0; i < 4; i++) quad.pos(i, quad.x(i) * cell, quad.y(i) * cell + lift, quad.z(i) * cell);
				quad.cullFace(edge(quad));
				if (quad.ambientOcclusion() == TriState.DEFAULT) quad.ambientOcclusion(byDefault);
				int tint = quad.tintIndex();
				if (tint == -1) {
					plain.emitter().copyFrom(quad).emit();
					return;
				}
				tinted.emitter().copyFrom(quad).tintIndex(-1).tag(tag(tints, new Tint(state, tint))).emit();
			});
			fluid(view, at, cell, lift, models, plain, tinted, tints);
		}
		return new BakedCells(plain.immutableCopy(), tinted.immutableCopy(), List.copyOf(tints));
	}

	private static int tag(List<Tint> tints, Tint wanted) {
		int known = tints.indexOf(wanted);
		if (known >= 0) return known + 1;
		tints.add(wanted);
		return tints.size();
	}

	/** One copy of a texture cut across so many cells, as {@link TextureSpan} cuts it; the quad still stands at its cell's place in the grid. */
	private static void span(MutableQuadView quad, AABB within, BlockPos at, int span, SpriteFinder sprites) {
		Vector3fc[] corners = new Vector3fc[4];
		long[] uvs = new long[4];
		for (int i = 0; i < 4; i++) {
			corners[i] = new Vector3f(quad.x(i) - at.getX(), quad.y(i) - at.getY(), quad.z(i) - at.getZ());
			uvs[i] = UVPair.pack(quad.u(i), quad.v(i));
		}
		long[] cut = TextureSpan.cut(quad.lightFace(), corners, uvs, sprites.find(quad), within, at.getX(), at.getY(), at.getZ(), span);
		if (cut != null) for (int i = 0; i < 4; i++) quad.uv(i, UVPair.unpackU(cut[i]), UVPair.unpackV(cut[i]));
	}

	/** A still source's surface, with nothing of its kind above it. */
	private static final float SOURCE_HEIGHT = 8.0F / 9.0F;

	/** The fluid in a cell, which no model draws: a still source's box, without the sides it shares with more of the same or a solid block hides. */
	private static void fluid(CellsView view, BlockPos at, float cell, float lift, BlockStateModelSet models, MutableMesh plain, MutableMesh tinted, List<Tint> tints) {
		FluidState fluid = view.getFluidState(at);
		if (fluid.isEmpty()) return;
		BlockState source = fluid.createLegacyBlock();
		TextureAtlasSprite sprite = models.get(source).particleMaterial().sprite();
		boolean water = fluid.is(FluidTags.WATER);
		float open = view.getFluidState(at.above()).getType() == fluid.getType() ? 0 : 1 - SOURCE_HEIGHT;
		int light = LightCoordsUtil.pack(source.getLightEmission(), 0);
		for (Direction face : Direction.values()) {
			BlockPos beside = at.relative(face);
			if (view.getFluidState(beside).getType() == fluid.getType() || view.getBlockState(beside).isSolidRender()) continue;
			QuadEmitter quad = (water ? tinted : plain).emitter();
			if (face.getAxis().isHorizontal()) quad.square(face, 0, 0, 1, 1 - open, 0);
			else quad.square(face, 0, 0, 1, 1, face == Direction.UP ? open : 0);
			for (int i = 0; i < 4; i++) {
				quad.pos(i, (at.getX() + quad.x(i)) * cell, (at.getY() + quad.y(i)) * cell + lift, (at.getZ() + quad.z(i)) * cell);
				quad.uv(i, i < 2 ? sprite.getU0() : sprite.getU1(), i == 0 || i == 3 ? sprite.getV0() : sprite.getV1());
			}
			quad.cullFace(edge(quad)).color(-1, -1, -1, -1).lightmap(light, light, light, light).atlas(QuadAtlas.BLOCK)
				.animated(sprite.contents().isAnimated()).chunkLayer(water ? ChunkSectionLayer.TRANSLUCENT : ChunkSectionLayer.SOLID)
				.ambientOcclusion(TriState.FALSE).tintIndex(-1);
			if (water) quad.tag(tag(tints, Tint.WATER));
			quad.emit();
		}
	}

	/** The side of the block this quad lies on, facing out of it, so a block against that side hides it; null for one further in. */
	private static Direction edge(MutableQuadView quad) {
		Direction face = quad.lightFace();
		int axis = face.getAxis().ordinal();
		float side = face.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1 : 0;
		for (int i = 0; i < 4; i++) if (Math.abs(quad.posByIndex(i, axis) - side) > EDGE) return null;
		return face;
	}

	private static BlockState[] grid(CellDesignsS2C.Design design, int turns) {
		int n = design.n(), height = design.height();
		BlockState air = Blocks.AIR.defaultBlockState();
		Rotation rotation = Rotation.values()[Math.floorMod(turns, 4)];
		List<BlockState> palette = new ArrayList<>();
		for (BlockState state : design.palette()) palette.add(state.rotate(rotation));
		BlockState[] grid = new BlockState[n * height * n];
		for (int y = 0; y < height; y++) for (int z = 0; z < n; z++) for (int x = 0; x < n; x++) {
			int cell = design.cells()[(y * n + z) * n + x] & 0xFF;
			int tx = x, tz = z;
			for (int i = 0; i < rotation.ordinal(); i++) {
				int was = tx;
				tx = n - 1 - tz;
				tz = was;
			}
			grid[(y * n + tz) * n + tx] = cell == 0 || cell > palette.size() ? air : palette.get(cell - 1);
		}
		return grid;
	}
}
