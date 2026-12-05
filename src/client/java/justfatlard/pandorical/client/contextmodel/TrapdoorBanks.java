package justfatlard.pandorical.client.contextmodel;

import com.mojang.math.Quadrant;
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
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A full rectangle of like trapdoors in one plane drawn as one. Each tile is put together from its
 * trapdoor's pieces for its state ({@code bottom}, {@code top} or {@code open}):
 * {@code <trapdoor>_mega_<state>}, the sheet's broad faces with the whole frame, cut on both of the
 * sheet's axes where the frame meets the panel so it keeps only the sides on the rectangle's
 * edge, its middle stretched over the rest; and the slab's thin edges, which are not stretched, in
 * the cut for the sides it keeps: {@code <trapdoor>_mega_<state>_rims_u_<x|l|r|lr>} and
 * {@code <trapdoor>_mega_<state>_rims_v_<x|t|b|tb>}. An open tile's pieces are turned to its facing.
 */
@Environment(EnvType.CLIENT)
public final class TrapdoorBanks implements ContextModels.Provider {
	private record Key(Block block, String piece) {}

	private static final Map<Key, ExtraModelKey<BlockStateModel>> KEYS = new HashMap<>();
	private static final java.util.Set<Block> BLOCKS = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
	private static final int MAX_TILES = 64;
	/** Where a trapdoor's frame meets its panel: two pixels of the sixteen. */
	static final float FRAME = 2.0F / 16.0F;
	private static final String[] STATES = {"bottom", "top", "open"};
	private static final String[] RIMS = {"rims_u_x", "rims_u_l", "rims_u_r", "rims_u_lr", "rims_v_x", "rims_v_t", "rims_v_b", "rims_v_tb"};

	/** What one tile draws: its sheet, cut on two axes, and its two sets of rims. */
	record Tile(String sheet, Sliced.Cut across, Sliced.Cut down, String rimsU, String rimsV) {}

	@Override
	public void scan(ResourceManager resources, ContextModels.Registrar add) {
		KEYS.clear();
		BLOCKS.clear();
		for (Block block : BuiltInRegistries.BLOCK) {
			if (!(block instanceof TrapDoorBlock)) continue;
			Identifier id = BuiltInRegistries.BLOCK.getKey(block);
			for (String state : STATES) {
				register(resources, add, block, id, state);
				for (String rims : RIMS) register(resources, add, block, id, state + "_" + rims);
			}
		}
	}

	private static void register(ResourceManager resources, ContextModels.Registrar add, Block block, Identifier id, String piece) {
		String path = id.getPath() + "_mega_" + piece;
		Identifier file = Identifier.fromNamespaceAndPath(id.getNamespace(), "models/block/" + path + ".json");
		if (resources.getResource(file).isEmpty()) return;
		// Baked once; cut to the tile's place, and an open one turned to its facing, as it is drawn.
		KEYS.put(new Key(block, piece), add.add(Identifier.fromNamespaceAndPath(id.getNamespace(), "block/" + path)));
		BLOCKS.add(block);
	}

	/** Vanilla's open-trapdoor turns: north as drawn, a quarter turn per facing. */
	private static Quadrant turn(Direction facing) {
		return switch (facing) {
			case EAST -> Quadrant.R90;
			case SOUTH -> Quadrant.R180;
			case WEST -> Quadrant.R270;
			default -> Quadrant.R0;
		};
	}

	@Override
	public boolean covers(Block block) {
		return BLOCKS.contains(block);
	}

	@Override
	public BlockStateModel pick(BlockState state, BlockAndTintGetter level, BlockPos pos, ContextModels.Lookup models) {
		if (KEYS.isEmpty() || !(state.getBlock() instanceof TrapDoorBlock)) return null;
		boolean open = state.getValue(TrapDoorBlock.OPEN);
		Direction facing = state.getValue(TrapDoorBlock.FACING);

		// The sheet's axes in the world: flat, east and south; standing, along the wall and down.
		Direction uDir = open ? modelWest(facing).getOpposite() : Direction.EAST;
		Direction vDir = open ? Direction.DOWN : Direction.SOUTH;

		Set<BlockPos> tiles = new HashSet<>();
		Deque<BlockPos> pending = new ArrayDeque<>();
		tiles.add(pos);
		pending.add(pos);
		while (!pending.isEmpty() && tiles.size() < MAX_TILES) {
			BlockPos at = pending.poll();
			for (BlockPos next : new BlockPos[] {at.relative(uDir), at.relative(uDir.getOpposite()),
					at.relative(vDir), at.relative(vDir.getOpposite())}) {
				if (tiles.contains(next) || !joins(level.getBlockState(next), state)) continue;
				tiles.add(next);
				pending.add(next);
			}
		}
		if (tiles.size() < 2) return null;

		int uMin = Integer.MAX_VALUE, uMax = Integer.MIN_VALUE, vMin = Integer.MAX_VALUE, vMax = Integer.MIN_VALUE;
		for (BlockPos tile : tiles) {
			int u = along(tile, pos, uDir), v = along(tile, pos, vDir);
			uMin = Math.min(uMin, u); uMax = Math.max(uMax, u);
			vMin = Math.min(vMin, v); vMax = Math.max(vMax, v);
		}
		if (tiles.size() != (uMax - uMin + 1) * (vMax - vMin + 1)) return null;

		String which = open ? "open" : state.getValue(TrapDoorBlock.HALF) == Half.TOP ? "top" : "bottom";
		Tile tile = tile(which, uMin == 0, uMax == 0, vMin == 0, vMax == 0);
		Quadrant turn = open ? turn(facing) : Quadrant.R0;
		BlockStateModel sheet = model(state.getBlock(), tile.sheet(), models);
		BlockStateModel rimsU = model(state.getBlock(), tile.rimsU(), models);
		BlockStateModel rimsV = model(state.getBlock(), tile.rimsV(), models);
		if (sheet == null || rimsU == null || rimsV == null) return null;
		return new Assembled(List.of(Sliced.of(sheet, turn, tile.across(), tile.down()),
			Turned.of(rimsU, turn), Turned.of(rimsV, turn)));
	}

	/**
	 * Which pieces a tile draws, in the sheet's terms, from where it lies in the rectangle: whether
	 * it is on the rectangle's u=0 side (l), its u=16 side (r), its v=0 side (t) and its v=16 side
	 * (b). u runs along the model's x; v runs along z lying flat and down y standing open, so an
	 * open tile's top is the model's high y.
	 */
	static Tile tile(String state, boolean l, boolean r, boolean t, boolean b) {
		Sliced.Cut across = new Sliced.Cut(Direction.Axis.X, FRAME, 1.0F - FRAME, l, r);
		Sliced.Cut down = state.equals("open")
			? new Sliced.Cut(Direction.Axis.Y, FRAME, 1.0F - FRAME, b, t)
			: new Sliced.Cut(Direction.Axis.Z, FRAME, 1.0F - FRAME, t, b);
		String rimsU = state + "_rims_u_" + (l ? "l" : "") + (r ? "r" : "") + (l || r ? "" : "x");
		String rimsV = state + "_rims_v_" + (t ? "t" : "") + (b ? "b" : "") + (t || b ? "" : "x");
		return new Tile(state, across, down, rimsU, rimsV);
	}

	private static BlockStateModel model(Block block, String piece, ContextModels.Lookup models) {
		ExtraModelKey<BlockStateModel> key = KEYS.get(new Key(block, piece));
		return key == null ? null : models.get(key);
	}

	/** The world direction of the open template's west side, once turned for its facing. */
	private static Direction modelWest(Direction facing) {
		return switch (facing) {
			case EAST -> Direction.NORTH;
			case SOUTH -> Direction.EAST;
			case WEST -> Direction.SOUTH;
			default -> Direction.WEST;
		};
	}

	private static int along(BlockPos tile, BlockPos origin, Direction dir) {
		return (tile.getX() - origin.getX()) * dir.getStepX() + (tile.getY() - origin.getY()) * dir.getStepY()
			+ (tile.getZ() - origin.getZ()) * dir.getStepZ();
	}

	private static boolean joins(BlockState other, BlockState like) {
		if (!other.is(like.getBlock()) || other.getValue(TrapDoorBlock.OPEN) != like.getValue(TrapDoorBlock.OPEN)) return false;
		if (like.getValue(TrapDoorBlock.OPEN)) return other.getValue(TrapDoorBlock.FACING) == like.getValue(TrapDoorBlock.FACING);
		return other.getValue(TrapDoorBlock.HALF) == like.getValue(TrapDoorBlock.HALF);
	}
}
