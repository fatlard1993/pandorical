package justfatlard.pandorical.client.structure;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import justfatlard.pandorical.client.structure.StructureManager.RelPosKey;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Map;

/**
 * The block light a structure carries with it: what its own glowing blocks give the blocks around
 * them, worked out in the structure's own coordinates, so it holds still as the structure sails.
 *
 * <p>A mod that lights its structure in the world moves light blocks along with it (big-boats
 * does), and the world's light round the hull then hops a block at a time, a level or two either
 * way, the whole time it is under way. A baked mesh cannot follow that without baking again
 * several times a second, so where the world's block light is no more than the structure's own
 * lamps could account for ({@link #bound}), the mesh takes the carried light instead
 * ({@link #carried}): steady while it sails, and baked again only for light from outside, a
 * lit harbour, a torch set beside it, or a dynamic light.
 *
 * <p>Carried light falls off one level a block, as the world's does, and like the world's light
 * round a structure, which is not in the world, it passes through the structure's own walls.
 *
 * <p>What it costs: within a lamp's reach, outside light no brighter than the lamp could explain
 * is not seen, so a ship's lantern hides a dim harbour light beside it; and light the structure
 * carries some other way than glowing blocks aboard is light from outside.
 */
final class CarriedLight {
	/**
	 * Levels the world's light round a lamp may stand above what the lamp gives and still be the
	 * lamp's: a block for the world's grid lying turned against the structure's, and for each of them
	 * rounding the lamp to a block; and one for big-boats moving its light blocks once the helm
	 * has crossed a block, and taking the old ones away one move late.
	 */
	static final int SLACK = 3;

	static final CarriedLight NONE = new CarriedLight(new int[0]);

	/** x, y, z and level of each glowing block, in turn. */
	private final int[] lamps;
	/** Per position asked: carried light in the low byte, bound plus one in the next; asked often while baking. */
	private final Long2IntOpenHashMap known = new Long2IntOpenHashMap();

	private CarriedLight(int[] lamps) {
		this.lamps = lamps;
		known.defaultReturnValue(-1);
	}

	/**
	 * Nothing for a structure drawn smaller than the world's blocks: the whole of it stands within a
	 * level or so of its lamps, where a level lost for each of its small blocks left all but the
	 * nearest dark, and whatever stands it there lights the world as brightly.
	 */
	static CarriedLight of(Map<RelPosKey, BlockState> blocks, float scale) {
		if (scale < 1.0F) return NONE;
		IntArrayList lamps = new IntArrayList();
		for (Map.Entry<RelPosKey, BlockState> entry : blocks.entrySet()) {
			int level = entry.getValue().getLightEmission();
			if (level <= 0) continue;
			RelPosKey at = entry.getKey();
			lamps.add(at.x());
			lamps.add(at.y());
			lamps.add(at.z());
			lamps.add(level);
		}
		return lamps.isEmpty() ? NONE : new CarriedLight(lamps.toIntArray());
	}

	/** The block light the structure's own lamps give this relative position, as the world's light would fall off. */
	int carried(int x, int y, int z) {
		return lookup(x, y, z) & 0xFF;
	}

	/** The most block light the world could show here from those lamps, wherever they were rounded to; -1 where none reach. */
	int bound(int x, int y, int z) {
		return ((lookup(x, y, z) >> 8) & 0xFF) - 1;
	}

	/** The world's block light here as a mesh takes it: the carried light, unless the world's is more than the lamps explain. */
	int masked(int worldBlock, int x, int y, int z) {
		if (lamps.length == 0) return worldBlock;
		return worldBlock <= bound(x, y, z) ? carried(x, y, z) : worldBlock;
	}

	/** Two positions this answers alike for have the same light whenever the world's light is the same at both. */
	int alike(int x, int y, int z) {
		return lamps.length == 0 ? 0 : lookup(x, y, z);
	}

	private int lookup(int x, int y, int z) {
		long key = BlockPos.asLong(x, y, z);
		int found = known.get(key);
		if (found != -1) return found;
		int carried = 0, bound = -1;
		for (int i = 0; i < lamps.length; i += 4) {
			int dx = x - lamps[i], dy = y - lamps[i + 1], dz = z - lamps[i + 2], level = lamps[i + 3];
			carried = Math.max(carried, level - (Math.abs(dx) + Math.abs(dy) + Math.abs(dz)));
			int reach = level - (int) Math.sqrt(dx * dx + dy * dy + dz * dz) + SLACK;
			if (reach > 0) bound = Math.max(bound, Math.min(15, reach));
		}
		int packed = Math.max(0, carried) | (bound + 1) << 8;
		known.put(key, packed);
		return packed;
	}
}
