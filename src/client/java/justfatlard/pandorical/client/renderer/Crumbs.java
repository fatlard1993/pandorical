package justfatlard.pandorical.client.renderer;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Where the crumbs come off a broken block whose shape the server set. Vanilla throws at least
 * eight from every box a shape is made of, which suits its own few; a finely carved shape is
 * hundreds, and would throw thousands. Such a shape throws a full block's worth, spread over it.
 */
@Environment(EnvType.CLIENT)
public final class Crumbs {
	private Crumbs() {}

	/** What a full block throws: four to a side. */
	public static final int MOST = 64;

	/** Whether vanilla would throw more than a full block's worth from this shape. */
	public static boolean tooMany(VoxelShape shape) {
		int[] thrown = {0};
		shape.forAllBoxes((x0, y0, z0, x1, y1, z1) -> thrown[0] += across(x1 - x0) * across(y1 - y0) * across(z1 - z0));
		return thrown[0] > MOST;
	}

	private static int across(double size) {
		return Math.max(2, (int) Math.ceil(Math.min(1, size) / 0.25));
	}

	/** {@link #MOST} places in the shape, from the block's corner: each box has its share by how much of the shape it is. */
	public static List<Vec3> in(VoxelShape shape, RandomSource random) {
		List<AABB> boxes = shape.toAabbs();
		double whole = 0;
		for (AABB box : boxes) whole += volume(box);
		List<Vec3> places = new ArrayList<>(MOST);
		int at = 0;
		double passed = 0;
		for (int i = 0; i < MOST; i++) {
			double here = (i + 0.5) / MOST * whole;
			while (at < boxes.size() - 1 && passed + volume(boxes.get(at)) < here) passed += volume(boxes.get(at++));
			AABB box = boxes.get(at);
			places.add(new Vec3(box.minX + random.nextDouble() * box.getXsize(), box.minY + random.nextDouble() * box.getYsize(), box.minZ + random.nextDouble() * box.getZsize()));
		}
		return places;
	}

	private static double volume(AABB box) {
		return box.getXsize() * box.getYsize() * box.getZsize();
	}
}
