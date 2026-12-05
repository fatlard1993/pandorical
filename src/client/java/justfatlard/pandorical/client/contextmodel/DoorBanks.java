package justfatlard.pandorical.client.contextmodel;

import com.mojang.math.Quadrant;
import justfatlard.pandorical.api.BlockMarkApi;
import justfatlard.pandorical.client.renderer.ClientBlockMarks;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.model.loading.v1.ExtraModelKey;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A full rectangle of like doors drawn as one door. Each leaf is put together from its door's
 * pieces: {@code <door>_mega_<bottom|top>_<left|right>[_edge]}, the leaf with both stiles (and,
 * on the bank's edge row, its outer rail), cut across its width where the stiles meet the panel
 * so it keeps only the stiles on the bank's edges, its middle stretched over the rest; and
 * {@code <door>_mega_bottom_<left|right>_handle} on the swinging leaf of the bottom row. All are
 * turned by vanilla's door rotation for the door's facing and swing.
 */
@Environment(EnvType.CLIENT)
public final class DoorBanks implements ContextModels.Provider {
	private record Key(Block block, String piece) {}

	private static final Map<Key, ExtraModelKey<BlockStateModel>> KEYS = new HashMap<>();
	private static final java.util.Set<Block> BLOCKS = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
	private static final int MAX_LEAVES = 64;
	/** Where a leaf's stiles meet its panel: the frame is three pixels of the sixteen. */
	static final float STILE = 3.0F / 16.0F;

	private static final String[] PIECES = {
		"bottom_left", "bottom_left_edge", "bottom_left_handle", "bottom_right", "bottom_right_edge", "bottom_right_handle",
		"top_left", "top_left_edge", "top_right", "top_right_edge"};

	/**
	 * What one leaf draws: its body, cut to keep the stile at the model's low-z end or its high-z
	 * end or both, and the handle's piece where it carries the handle.
	 */
	record Leaf(String body, boolean keepLow, boolean keepHigh, String handle) {}

	@Override
	public void scan(ResourceManager resources, ContextModels.Registrar add) {
		KEYS.clear();
		BLOCKS.clear();
		for (Block block : BuiltInRegistries.BLOCK) {
			if (!isDoor(block.defaultBlockState())) continue;
			Identifier id = BuiltInRegistries.BLOCK.getKey(block);
			for (String piece : PIECES) {
				String path = id.getPath() + "_mega_" + piece;
				Identifier file = Identifier.fromNamespaceAndPath(id.getNamespace(), "models/block/" + path + ".json");
				if (resources.getResource(file).isEmpty()) continue;
				// Baked once, cut to the leaf's place and turned to its facing as it is drawn.
				KEYS.put(new Key(block, piece), add.add(Identifier.fromNamespaceAndPath(id.getNamespace(), "block/" + path)));
				BLOCKS.add(block);
			}
		}
	}

	/** Must match vanilla's door blockstate rotations. */
	private static Quadrant turn(Direction facing, DoorHingeSide hinge, boolean open) {
		int y = switch (facing) {
			case EAST -> 0;
			case SOUTH -> 90;
			case WEST -> 180;
			default -> 270;
		};
		if (open) y += hinge == DoorHingeSide.LEFT ? 90 : 270;
		return Quadrant.parseJson(y % 360);
	}

	/** The world direction of the model's low-z end for a closed door, which is where a left hinge hangs. */
	private static Direction lowEnd(Direction facing) {
		return switch (facing) {
			case EAST -> Direction.NORTH;
			case SOUTH -> Direction.EAST;
			case WEST -> Direction.SOUTH;
			default -> Direction.WEST;
		};
	}

	@Override
	public boolean covers(Block block) {
		return BLOCKS.contains(block);
	}

	@Override
	public BlockStateModel pick(BlockState state, BlockAndTintGetter level, BlockPos pos, ContextModels.Lookup models) {
		if (KEYS.isEmpty() || !isDoor(state)) return null;
		DoubleBlockHalf half = state.getValue(DoorBlock.HALF);
		BlockPos foot = half == DoubleBlockHalf.LOWER ? pos : pos.below();
		BlockState footState = level.getBlockState(foot);
		if (!footState.is(state.getBlock())) return null;

		Direction facing = state.getValue(DoorBlock.FACING);
		DoorHingeSide hinge = state.getValue(DoorBlock.HINGE);
		boolean open = state.getValue(DoorBlock.OPEN);

		// Leaves run along the wall while the door is closed, and out from it once it has swung.
		Direction along = open ? facing : facing.getClockWise();
		// A single leaf is vanilla's to draw, unless it slides.
		boolean sliding = ClientBlockMarks.has(foot, BlockMarkApi.DOOR_SLIDING);
		Set<BlockPos> leaves = ClientBlockMarks.has(foot, BlockMarkApi.DOOR_DETACHED) ? Set.of(foot) : bank(level, foot, footState, along, sliding);
		if (leaves.size() < 2 && !sliding) return null;

		int sMin = Integer.MAX_VALUE, sMax = Integer.MIN_VALUE, rMin = Integer.MAX_VALUE, rMax = Integer.MIN_VALUE;
		for (BlockPos leaf : leaves) {
			int s = (leaf.getX() - foot.getX()) * along.getStepX() + (leaf.getZ() - foot.getZ()) * along.getStepZ();
			int r = (leaf.getY() - foot.getY()) / 2;
			sMin = Math.min(sMin, s); sMax = Math.max(sMax, s);
			rMin = Math.min(rMin, r); rMax = Math.max(rMax, r);
		}
		if (leaves.size() != (sMax - sMin + 1) * (rMax - rMin + 1)) return null;

		// The hinge end: where the left hinge hangs while closed, and back toward the wall once open.
		Direction hingeEnd = open ? facing.getOpposite()
			: hinge == DoorHingeSide.LEFT ? lowEnd(facing) : lowEnd(facing).getOpposite();
		boolean hingeOuter = !leaves.contains(foot.relative(hingeEnd));
		boolean swingOuter = !leaves.contains(foot.relative(hingeEnd.getOpposite()));

		Leaf leaf = leaf(half, hinge, open, sliding, hingeOuter, swingOuter,
			!leaves.contains(foot.below(2)), !leaves.contains(foot.above(2)));
		Quadrant turn = turn(facing, hinge, open);
		BlockStateModel body = model(state.getBlock(), leaf.body(), models);
		if (body == null) return null;
		BlockStateModel cut = Sliced.of(body, turn,
			new Sliced.Cut(Direction.Axis.Z, STILE, 1.0F - STILE, leaf.keepLow(), leaf.keepHigh()));
		if (leaf.handle() == null) return cut;
		BlockStateModel handle = model(state.getBlock(), leaf.handle(), models);
		return handle == null ? null : new Assembled(List.of(cut, Turned.of(handle, turn)));
	}

	/**
	 * Which pieces a leaf draws, from where it stands in its bank: whether nothing of the bank lies
	 * beyond its hinge end, its swinging end, below it and above it.
	 */
	static Leaf leaf(DoubleBlockHalf half, DoorHingeSide hinge, boolean open, boolean sliding,
			boolean hingeOuter, boolean swingOuter, boolean bottomRow, boolean topRow) {
		// The model's low-z end is the hinge on an unflipped sheet and the swinging edge on a
		// flipped one; vanilla flips the sheet for a right hinge and again for an open leaf.
		boolean flip = (hinge == DoorHingeSide.RIGHT) != open;
		String hand = flip ? "right" : "left";
		boolean lower = half == DoubleBlockHalf.LOWER;
		boolean edge = lower ? bottomRow : topRow;
		String body = (lower ? "bottom_" : "top_") + hand + (edge ? "_edge" : "");
		String handle = lower && bottomRow && swingOuter && !sliding ? "bottom_" + hand + "_handle" : null;
		return new Leaf(body, flip ? swingOuter : hingeOuter, flip ? hingeOuter : swingOuter, handle);
	}

	private static BlockStateModel model(Block block, String piece, ContextModels.Lookup models) {
		ExtraModelKey<BlockStateModel> key = KEYS.get(new Key(block, piece));
		return key == null ? null : models.get(key);
	}

	private static Set<BlockPos> bank(BlockAndTintGetter level, BlockPos foot, BlockState like, Direction along, boolean sliding) {
		Set<BlockPos> found = new HashSet<>();
		Deque<BlockPos> pending = new ArrayDeque<>();
		found.add(foot);
		pending.add(foot);

		while (!pending.isEmpty() && found.size() < MAX_LEAVES) {
			BlockPos at = pending.poll();
			for (BlockPos next : new BlockPos[] {at.relative(along), at.relative(along.getOpposite()),
					at.above(2), at.below(2)}) {
				if (found.contains(next) || !joins(level.getBlockState(next), like)) continue;
				if (ClientBlockMarks.has(next, BlockMarkApi.DOOR_DETACHED) || ClientBlockMarks.has(next, BlockMarkApi.DOOR_SLIDING) != sliding) continue;
				found.add(next);
				pending.add(next);
			}
		}
		return found;
	}

	private static boolean joins(BlockState state, BlockState like) {
		return state.is(like.getBlock())
			&& state.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER
			&& state.getValue(DoorBlock.FACING) == like.getValue(DoorBlock.FACING)
			&& state.getValue(DoorBlock.HINGE) == like.getValue(DoorBlock.HINGE)
			&& state.getValue(DoorBlock.OPEN) == like.getValue(DoorBlock.OPEN);
	}

	/** By properties, not class: a synced door's stand-in need not be a DoorBlock. */
	static boolean isDoor(BlockState state) {
		return state.hasProperty(DoorBlock.HALF) && state.hasProperty(DoorBlock.HINGE)
			&& state.hasProperty(DoorBlock.FACING) && state.hasProperty(DoorBlock.OPEN);
	}
}
