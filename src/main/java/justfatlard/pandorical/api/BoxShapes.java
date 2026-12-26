package justfatlard.pandorical.api;

import it.unimi.dsi.fastutil.doubles.DoubleArrayList;
import it.unimi.dsi.fastutil.doubles.DoubleList;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.BitSetDiscreteVoxelShape;
import net.minecraft.world.phys.shapes.DiscreteVoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;
import java.util.function.ToDoubleFunction;

/**
 * Many boxes made one shape in a single pass. The game's own {@link Shapes#or} goes over everything
 * joined so far for each box added, which for the hundred or so boxes of a detailed block takes
 * milliseconds; the shape that comes out is the same.
 */
public final class BoxShapes {
	/** How near two edges are for the game to take them for one. */
	private static final double SAME = 1.0E-7;

	private BoxShapes() {}

	/** Everything any of these boxes covers, in as few boxes as the game's own optimizing leaves; empty for none. */
	public static VoxelShape union(List<AABB> boxes) {
		List<AABB> solid = boxes.stream()
			.filter(box -> box.getXsize() >= SAME && box.getYsize() >= SAME && box.getZsize() >= SAME).toList();
		if (solid.isEmpty()) return Shapes.empty();
		List<AABB> fewest = solid.size() == 1 ? solid : grid(solid).toAabbs();
		return fewest.size() == 1 ? Shapes.create(fewest.getFirst()) : grid(fewest);
	}

	private static VoxelShape grid(List<AABB> boxes) {
		DoubleList xs = edges(boxes, box -> box.minX, box -> box.maxX);
		DoubleList ys = edges(boxes, box -> box.minY, box -> box.maxY);
		DoubleList zs = edges(boxes, box -> box.minZ, box -> box.maxZ);
		BitSetDiscreteVoxelShape cells = new BitSetDiscreteVoxelShape(xs.size() - 1, ys.size() - 1, zs.size() - 1);
		for (AABB box : boxes) {
			int toX = index(xs, box.maxX), toY = index(ys, box.maxY), toZ = index(zs, box.maxZ);
			for (int x = index(xs, box.minX); x < toX; x++) {
				for (int y = index(ys, box.minY); y < toY; y++) {
					for (int z = index(zs, box.minZ); z < toZ; z++) cells.fill(x, y, z);
				}
			}
		}
		return new Grid(cells, xs, ys, zs);
	}

	private static DoubleList edges(List<AABB> boxes, ToDoubleFunction<AABB> min, ToDoubleFunction<AABB> max) {
		double[] all = new double[boxes.size() * 2];
		int count = 0;
		for (AABB box : boxes) {
			all[count++] = min.applyAsDouble(box);
			all[count++] = max.applyAsDouble(box);
		}
		java.util.Arrays.sort(all);
		DoubleArrayList edges = new DoubleArrayList();
		for (double edge : all) {
			if (edges.isEmpty() || edge - edges.getDouble(edges.size() - 1) >= SAME) edges.add(edge);
		}
		return edges;
	}

	/** Where this edge is among them: the last one not past it, since one taken for the same is kept at its lowest. */
	private static int index(DoubleList edges, double at) {
		int low = 0, high = edges.size() - 1;
		while (low < high) {
			int middle = (low + high + 1) >>> 1;
			if (edges.getDouble(middle) <= at) low = middle;
			else high = middle - 1;
		}
		return low;
	}

	private static final class Grid extends VoxelShape {
		private final DoubleList xs, ys, zs;

		private Grid(DiscreteVoxelShape cells, DoubleList xs, DoubleList ys, DoubleList zs) {
			super(cells);
			this.xs = xs;
			this.ys = ys;
			this.zs = zs;
		}

		@Override
		public DoubleList getCoords(Direction.Axis axis) {
			return switch (axis) {
				case X -> xs;
				case Y -> ys;
				case Z -> zs;
			};
		}
	}
}
