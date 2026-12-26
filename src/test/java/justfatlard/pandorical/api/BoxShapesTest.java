package justfatlard.pandorical.api;

import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** One pass over the boxes gives what the game's own joining, box by box, gives, and much sooner. */
class BoxShapesTest {
	/** The game's way: each box joined to all before it, then again for as few boxes as will do. */
	private static VoxelShape joined(List<AABB> boxes) {
		VoxelShape shape = Shapes.empty();
		for (AABB box : boxes) shape = Shapes.joinUnoptimized(shape, Shapes.create(box), BooleanOp.OR);
		return shape.optimize();
	}

	private static List<AABB> cells(Random random, int n, double lift, double filled) {
		List<AABB> boxes = new ArrayList<>();
		double cell = 1.0 / n;
		for (int y = 0; y < n; y++) for (int z = 0; z < n; z++) for (int x = 0; x < n; x++) {
			if (random.nextDouble() < filled) boxes.add(new AABB(x * cell, y * cell + lift, z * cell, (x + 1) * cell, (y + 1) * cell + lift, (z + 1) * cell));
		}
		return boxes;
	}

	private static List<AABB> anywhere(Random random, int count) {
		List<AABB> boxes = new ArrayList<>();
		for (int i = 0; i < count; i++) {
			double x = random.nextDouble(), y = random.nextDouble(), z = random.nextDouble();
			boxes.add(new AABB(x, y, z, x + random.nextDouble(), y + random.nextDouble(), z + random.nextDouble()));
		}
		return boxes;
	}

	private static void same(List<AABB> boxes, String what) {
		VoxelShape ours = BoxShapes.union(boxes), theirs = joined(boxes);
		assertTrue(!Shapes.joinIsNotEmpty(ours, theirs, BooleanOp.NOT_SAME), what + ": covers something else");
		assertEquals(theirs.bounds(), ours.bounds(), what);
		for (Direction side : Direction.values()) {
			assertTrue(!Shapes.joinIsNotEmpty(ours.getFaceShape(side), theirs.getFaceShape(side), BooleanOp.NOT_SAME), what + ": " + side + " face");
		}
		assertTrue(ours.toAabbs().size() <= theirs.toAabbs().size(), what + ": in " + ours.toAabbs().size() + " boxes, not " + theirs.toAabbs().size());
	}

	@Test
	void whatTheGameGives() {
		Random random = new Random(11);
		for (int n : new int[] {1, 2, 3, 5, 8, 10, 16}) for (double lift : new double[] {0, 0.5, 0.0625, 0.3}) for (double filled : new double[] {0.05, 0.4, 1}) {
			List<AABB> boxes = cells(random, n, lift, filled);
			if (n == 16 && boxes.size() > 400) boxes = boxes.subList(0, 400);
			if (!boxes.isEmpty()) same(boxes, n + " cells, lifted " + lift + ", " + filled + " full");
		}
		for (int i = 0; i < 60; i++) same(anywhere(random, 1 + i % 12), "boxes anywhere, " + i);
	}

	/** Boxes that arrive as floats meet at edges a hair apart, which are one edge. */
	@Test
	void edgesAHairApartAreOne() {
		List<AABB> two = List.of(new AABB(0, 0, 0, 0.3, 1, 1), new AABB(0.3 + 2.0E-8, 0, 0, 1, 1, 1));
		same(two, "a hair apart");
		assertEquals(1, BoxShapes.union(two).toAabbs().size());
	}

	@Test
	void noneAndWhole() {
		assertTrue(BoxShapes.union(List.of()).isEmpty());
		assertTrue(BoxShapes.union(List.of(new AABB(0, 0, 0, 1, 0, 1))).isEmpty(), "a box of no height is nothing");
		assertSame(Shapes.block(), BoxShapes.union(cells(new Random(1), 4, 0, 1)), "a full block is the game's full block");
	}

	@Test
	void muchSooner() {
		List<AABB> boxes = cells(new Random(3), 16, 0.3, 0.1);
		List<Long> ours = new ArrayList<>(), theirs = new ArrayList<>();
		for (int i = 0; i < 9; i++) {
			long from = System.nanoTime();
			BoxShapes.union(boxes);
			ours.add(System.nanoTime() - from);
			from = System.nanoTime();
			joined(boxes);
			theirs.add(System.nanoTime() - from);
		}
		ours.sort(Comparator.naturalOrder());
		theirs.sort(Comparator.naturalOrder());
		System.out.println("[box shapes] " + boxes.size() + " boxes: " + ours.get(4) / 1000 + " us, the game's way " + theirs.get(4) / 1000 + " us");
		assertTrue(ours.get(4) * 5 < theirs.get(4), "one pass takes " + ours.get(4) + " ns, box by box " + theirs.get(4));
	}
}
