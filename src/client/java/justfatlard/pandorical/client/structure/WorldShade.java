package justfatlard.pandorical.client.structure;

import it.unimi.dsi.fastutil.longs.Long2FloatMap;
import it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import justfatlard.pandorical.client.structure.StructureManager.StructurePoseSnapshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.BlockGetter;

/**
 * The soft shadow the world's blocks cast on a model standing among them, as smooth lighting casts
 * it on a full block standing there: a face is darkest where it meets the floor or a wall. The
 * blocks of a model shade each other in the bake; this is what the blocks round it add.
 *
 * <p>For a structure drawn smaller than the world's blocks and standing still. At full size a
 * structure is a ship or the like, whose own blocks are its surroundings.
 */
public final class WorldShade {
	private static final int CORNERS = 4;

	private final BlockGetter level;
	private final StructurePoseSnapshot pose;
	private final double cos, sin;
	/** What each world cell read gives, to be compared with later. */
	private final Long2FloatOpenHashMap read = new Long2FloatOpenHashMap();
	/** Per side, per world cell in front of a face: the shade at its corners, (0,0), (1,0), (0,1), (1,1). */
	@SuppressWarnings("unchecked")
	private final Long2ObjectOpenHashMap<float[]>[] corners = new Long2ObjectOpenHashMap[6];

	WorldShade(BlockGetter level, StructurePoseSnapshot pose) {
		this.level = level;
		this.pose = pose;
		double yaw = Math.toRadians(pose.yaw());
		this.cos = Math.cos(yaw);
		this.sin = Math.sin(yaw);
	}

	/** Whether this was taken at this pose; once the structure has moved, its surroundings are others. */
	boolean at(StructurePoseSnapshot now) {
		return pose.equals(now);
	}

	/** Whether the blocks around still cast what they cast when it was taken. */
	boolean holds() {
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (Long2FloatMap.Entry each : read.long2FloatEntrySet()) {
			if (shadeOf(at.set(each.getLongKey())) != each.getFloatValue()) return false;
		}
		return true;
	}

	/**
	 * How much of its brightness a face keeps at each of its four vertices.
	 *
	 * @param place the vertices, x y z in turn, in the structure's coordinates as drawn (scaled, not turned)
	 * @param side the way the face looks, before the structure's turn
	 */
	void at(float[] place, Direction side, float[] into) {
		double[] world = new double[CORNERS * 3];
		double midX = 0, midY = 0, midZ = 0;
		for (int i = 0; i < CORNERS; i++) {
			double x = place[i * 3], z = place[i * 3 + 2];
			midX += world[i * 3] = pose.x() + x * cos - z * sin;
			midY += world[i * 3 + 1] = pose.y() + place[i * 3 + 1];
			midZ += world[i * 3 + 2] = pose.z() + x * sin + z * cos;
		}
		Direction facing = turned(side);
		// Just past the face: on a side of its block that is the cell beside it, and further in, its own.
		double out = 1.0E-3;
		int x = Mth.floor(midX / CORNERS + facing.getStepX() * out);
		int y = Mth.floor(midY / CORNERS + facing.getStepY() * out);
		int z = Mth.floor(midZ / CORNERS + facing.getStepZ() * out);
		float[] shade = cornersOf(x, y, z, facing);
		Direction.Axis a = axisA(facing), b = axisB(facing);
		for (int i = 0; i < CORNERS; i++) {
			double wx = world[i * 3] - x, wy = world[i * 3 + 1] - y, wz = world[i * 3 + 2] - z;
			float s = (float) Math.clamp(a.choose(wx, wy, wz), 0.0, 1.0);
			float t = (float) Math.clamp(b.choose(wx, wy, wz), 0.0, 1.0);
			into[i] = Mth.lerp(t, Mth.lerp(s, shade[0], shade[1]), Mth.lerp(s, shade[2], shade[3]));
		}
	}

	private Direction turned(Direction side) {
		if (side.getAxis() == Direction.Axis.Y) return side;
		double x = side.getStepX() * cos - side.getStepZ() * sin;
		double z = side.getStepX() * sin + side.getStepZ() * cos;
		if (Math.abs(x) >= Math.abs(z)) return x > 0 ? Direction.EAST : Direction.WEST;
		return z > 0 ? Direction.SOUTH : Direction.NORTH;
	}

	private static Direction.Axis axisA(Direction facing) {
		return facing.getAxis() == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X;
	}

	private static Direction.Axis axisB(Direction facing) {
		return facing.getAxis() == Direction.Axis.Y ? Direction.Axis.Z : Direction.Axis.Y;
	}

	/** As the game's own lighter: a corner is the mean of the four cells round it, and one behind two walls takes the wall's. */
	private float[] cornersOf(int x, int y, int z, Direction facing) {
		Long2ObjectOpenHashMap<float[]> known = corners[facing.ordinal()];
		if (known == null) known = corners[facing.ordinal()] = new Long2ObjectOpenHashMap<>();
		long key = BlockPos.asLong(x, y, z);
		float[] shade = known.get(key);
		if (shade != null) return shade;
		shade = new float[CORNERS];
		BlockPos front = new BlockPos(x, y, z);
		float middle = shadeAt(front);
		for (int i = 0; i < CORNERS; i++) {
			BlockPos besideA = front.relative(axisA(facing), (i & 1) == 0 ? -1 : 1);
			int stepB = (i & 2) == 0 ? -1 : 1;
			BlockPos besideB = front.relative(axisB(facing), stepB);
			float sideA = shadeAt(besideA);
			boolean walled = blocks(besideA.relative(facing)) && blocks(besideB.relative(facing));
			float corner = walled ? sideA : shadeAt(besideA.relative(axisB(facing), stepB));
			shade[i] = (middle + sideA + shadeAt(besideB) + corner) / 4.0F;
		}
		known.put(key, shade);
		return shade;
	}

	/** The cells that only decide whether a corner is walled in are read as well, so {@link #holds} sees them change. */
	private boolean blocks(BlockPos at) {
		shadeAt(at);
		return !level.getBlockState(at).isLightPermeable();
	}

	private float shadeAt(BlockPos at) {
		float shade = shadeOf(at);
		read.put(at.asLong(), shade);
		return shade;
	}

	private float shadeOf(BlockPos at) {
		return level.getBlockState(at).getShadeBrightness(level, at);
	}
}
