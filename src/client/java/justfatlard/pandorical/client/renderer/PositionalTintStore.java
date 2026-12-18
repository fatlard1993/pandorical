package justfatlard.pandorical.client.renderer;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadTransform;
import justfatlard.pandorical.client.mixin.SingleQuadParticleAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.StampedLock;

public final class PositionalTintStore {
	private PositionalTintStore() {}

	private static final int UNTINTED = -1;

	/** Written on the client thread, read by the chunk builders as they mesh; zero is unpainted. */
	private static final Long2IntOpenHashMap painted = new Long2IntOpenHashMap();
	private static final StampedLock lock = new StampedLock();

	private static int paintedAt(long pos) {
		long stamp = lock.readLock();
		try {
			return painted.get(pos);
		} finally {
			lock.unlockRead(stamp);
		}
	}

	/** A zero fallback means untinted. */
	public static BlockTintSource source(int fallback) {
		int unpainted = fallback == 0 ? UNTINTED : fallback;
		return new BlockTintSource() {
			@Override
			public int color(BlockState state) {
				return unpainted;
			}

			@Override
			public int colorInWorld(BlockState state, BlockAndTintGetter level, BlockPos pos) {
				int argb = paintedAt(pos.asLong());
				return argb == 0 ? unpainted : argb;
			}
		};
	}

	/** Each positional block, and its colour wherever nobody has painted. */
	private static final Map<Block, Integer> positional = new ConcurrentHashMap<>();

	public static void track(int fallback, Block... blocks) {
		int unpainted = fallback == 0 ? UNTINTED : fallback;
		for (Block block : blocks) positional.put(block, unpainted);
	}

	/** A positional block's unpainted look, its tint index 1: drawn as it is, white. */
	public static final BlockTintSource UNPAINTED_LOOK = new BlockTintSource() {
		@Override
		public int color(BlockState state) {
			return UNTINTED;
		}
	};

	private static final QuadTransform NO_COLOUR_LAYER = quad -> quad.tintIndex() != 0;
	private static final QuadTransform NO_UNPAINTED_LOOK = quad -> quad.tintIndex() != 1;
	private static final QuadTransform NEITHER = quad -> quad.tintIndex() != 0 && quad.tintIndex() != 1;

	/**
	 * The faces a positional block leaves out here, or null for none: its colour layer (tint index
	 * 0) where the colour has no alpha, and its unpainted look (tint index 1) where it is painted.
	 * Vanilla's cutout would drop a layer without alpha anyway, but Sodium draws every tint opaque.
	 */
	public static QuadTransform leftOut(BlockState state, BlockPos pos) {
		Integer unpainted = positional.get(state.getBlock());
		if (unpainted == null) return null;
		int argb = paintedAt(pos.asLong());
		boolean noLayer = ((argb == 0 ? unpainted : argb) >>> 24) == 0;
		if (argb == 0) return noLayer ? NO_COLOUR_LAYER : null;
		return noLayer ? NEITHER : NO_UNPAINTED_LOOK;
	}

	/** Set around a block's animateTick, read as each of its particles is created. Zero is none. */
	private static int emitting;

	public static void emitFrom(BlockState state, BlockPos pos) {
		emitting = positional.containsKey(state.getBlock()) ? paintedAt(pos.asLong()) : 0;
	}

	public static void doneEmitting() {
		emitting = 0;
	}

	/**
	 * Replaces the colour, keeping its brightest channel; multiplying leaves purple purple. A
	 * particle whose sprite has a grey twin in its atlas, {@code <sprite>_grey}, wears that: a tint
	 * only multiplies, and blue over vanilla's orange flame is all but black.
	 */
	public static void tintParticle(Particle particle) {
		if (emitting == 0 || !(particle instanceof SingleQuadParticle quad)) return;
		var colours = (SingleQuadParticleAccessor) quad;
		TextureAtlasSprite grey = greyTwin(colours.pandorical$sprite());
		if (grey != null) colours.pandorical$setSprite(grey);
		float bright = Math.max(colours.pandorical$rCol(), Math.max(colours.pandorical$gCol(), colours.pandorical$bCol()));
		quad.setColor(
			((emitting >> 16) & 0xFF) / 255F * bright,
			((emitting >> 8) & 0xFF) / 255F * bright,
			(emitting & 0xFF) / 255F * bright);
	}

	/** Each sprite's grey twin, or itself where it has none; dropped whenever atlases may change. */
	private static final Map<TextureAtlasSprite, TextureAtlasSprite> GREY = new java.util.IdentityHashMap<>();

	private static TextureAtlasSprite greyTwin(TextureAtlasSprite sprite) {
		if (sprite == null) return null;
		TextureAtlasSprite twin = GREY.computeIfAbsent(sprite, s -> {
			// A sprite knows its atlas by texture path; the manager keys them otherwise.
			TextureAtlas[] atlas = {null};
			Minecraft.getInstance().getAtlasManager().forEach((id, each) -> {
				if (each.location().equals(s.atlasLocation())) atlas[0] = each;
			});
			if (atlas[0] == null) return s;
			TextureAtlasSprite found = atlas[0].getSprite(s.contents().name().withSuffix("_grey"));
			return found == atlas[0].missingSprite() ? s : found;
		});
		return twin == sprite ? null : twin;
	}

	/** Zero removes. Chunk meshes keep the colour they were baked with until redrawn. */
	public static void paint(long pos, int argb) {
		long stamp = lock.writeLock();
		try {
			if (argb == 0) {
				painted.remove(pos);
			} else {
				painted.put(pos, argb);
			}
		} finally {
			lock.unlockWrite(stamp);
		}
		redraw(BlockPos.of(pos));
	}

	public static void clear() {
		long stamp = lock.writeLock();
		try {
			painted.clear();
		} finally {
			lock.unlockWrite(stamp);
		}
		// The blocks tracked came from one server's tint groups and mean nothing on the next.
		positional.clear();
		// Its resource pack built the atlas the twins were found in.
		GREY.clear();
	}

	private static void redraw(BlockPos pos) {
		Minecraft client = Minecraft.getInstance();
		if (client == null || client.level == null) return;

		client.level.setSectionDirtyWithNeighbors(
			SectionPos.blockToSectionCoord(pos.getX()),
			SectionPos.blockToSectionCoord(pos.getY()),
			SectionPos.blockToSectionCoord(pos.getZ()));
	}
}
