package justfatlard.pandorical.client.renderer;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import justfatlard.pandorical.client.mixin.SingleQuadParticleAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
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

	/**
	 * Whether the block's tinted faces are left out here: its colour has no alpha. Vanilla's cutout
	 * would drop them anyway, but Sodium makes every tint opaque, so they are never drawn instead.
	 */
	public static boolean hidesTinted(BlockState state, BlockPos pos) {
		Integer unpainted = positional.get(state.getBlock());
		if (unpainted == null) return false;
		int argb = paintedAt(pos.asLong());
		return ((argb == 0 ? unpainted : argb) >>> 24) == 0;
	}

	/** Set around a block's animateTick, read as each of its particles is created. Zero is none. */
	private static int emitting;

	public static void emitFrom(BlockState state, BlockPos pos) {
		emitting = positional.containsKey(state.getBlock()) ? paintedAt(pos.asLong()) : 0;
	}

	public static void doneEmitting() {
		emitting = 0;
	}

	/** Replaces the colour, keeping its brightest channel; multiplying leaves purple purple. */
	public static void tintParticle(Particle particle) {
		if (emitting == 0 || !(particle instanceof SingleQuadParticle quad)) return;
		var colours = (SingleQuadParticleAccessor) quad;
		float bright = Math.max(colours.pandorical$rCol(), Math.max(colours.pandorical$gCol(), colours.pandorical$bCol()));
		quad.setColor(
			((emitting >> 16) & 0xFF) / 255F * bright,
			((emitting >> 8) & 0xFF) / 255F * bright,
			(emitting & 0xFF) / 255F * bright);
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
