package justfatlard.pandorical.client.contextmodel;

import com.mojang.math.Quadrant;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

import java.util.HashMap;
import java.util.Map;

/**
 * A fence arm ends aimed at the middle of the door's block, but the panel hugs its far edge, so a
 * door with a fence arm reaching it takes
 * {@code <door>_<lower|upper>_<hinge>[_open]_jamb_<left|right|both>}, drawn facing east and turned
 * to the door's facing the way vanilla's door blockstate turns it (no uvlock). A model with the
 * facing baked into its name, {@code ..._jamb_<side>_<facing>}, is taken over the turned one where
 * it exists.
 */
@Environment(EnvType.CLIENT)
public final class DoorJambs implements ContextModels.Provider {
	private record Key(Block block, DoubleBlockHalf half, DoorHingeSide hinge, boolean open, String side, Direction facing) {}

	private static final Map<Key, Turned.Pick> KEYS = new HashMap<>();
	private static final java.util.Set<Block> BLOCKS = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
	private static final String[] SIDES = {"left", "right", "both"};

	@Override
	public void scan(ResourceManager resources, ContextModels.Registrar add) {
		KEYS.clear();
		BLOCKS.clear();
		for (Block block : BuiltInRegistries.BLOCK) {
			if (!isDoor(block.defaultBlockState())) continue;
			Identifier id = BuiltInRegistries.BLOCK.getKey(block);
			for (DoubleBlockHalf half : DoubleBlockHalf.values()) {
				for (DoorHingeSide hinge : DoorHingeSide.values()) {
					for (boolean open : new boolean[] {false, true}) {
						for (String side : SIDES) {
							for (Direction facing : Direction.Plane.HORIZONTAL) {
								String turned = id.getPath() + "_" + half.getSerializedName() + "_" + hinge.getSerializedName()
									+ (open ? "_open" : "") + "_jamb_" + side;
								String baked = turned + "_" + facing.getSerializedName();
								Key key = new Key(block, half, hinge, open, side, facing);
								if (exists(resources, id, baked)) {
									KEYS.put(key, new Turned.Pick(add.add(Identifier.fromNamespaceAndPath(id.getNamespace(), "block/" + baked)), Quadrant.R0));
									BLOCKS.add(block);
								} else if (exists(resources, id, turned)) {
									// Baked once - the registrar hands back the same key for the same model - and turned as it is drawn.
									KEYS.put(key, new Turned.Pick(add.add(Identifier.fromNamespaceAndPath(id.getNamespace(), "block/" + turned)), turn(facing)));
									BLOCKS.add(block);
								}
							}
						}
					}
				}
			}
		}
	}

	private static boolean exists(ResourceManager resources, Identifier block, String model) {
		return resources.getResource(Identifier.fromNamespaceAndPath(block.getNamespace(), "models/block/" + model + ".json")).isPresent();
	}

	/** Vanilla's door blockstate turn for a closed door of this facing; the jamb model is drawn facing east. */
	private static Quadrant turn(Direction facing) {
		return switch (facing) {
			case SOUTH -> Quadrant.R90;
			case WEST -> Quadrant.R180;
			case NORTH -> Quadrant.R270;
			default -> Quadrant.R0;
		};
	}

	@Override
	public boolean covers(Block block) {
		return BLOCKS.contains(block);
	}

	@Override
	public BlockStateModel pick(BlockState state, BlockAndTintGetter level, BlockPos pos, ContextModels.Lookup models) {
		if (KEYS.isEmpty() || !isDoor(state)) return null;
		Direction facing = state.getValue(DoorBlock.FACING);
		DoubleBlockHalf half = state.getValue(DoorBlock.HALF);
		boolean left = fenceReaches(level, pos, facing.getCounterClockWise());
		boolean right = fenceReaches(level, pos, facing.getClockWise());
		if (!left && !right) return null;
		String side = left && right ? "both" : (left ? "left" : "right");
		Turned.Pick key = KEYS.get(new Key(state.getBlock(), half,
			state.getValue(DoorBlock.HINGE), state.getValue(DoorBlock.OPEN), side, facing));
		return key == null ? null : key.get(models);
	}

	private static boolean fenceReaches(BlockAndTintGetter level, BlockPos door, Direction side) {
		BlockState there = level.getBlockState(door.relative(side));
		if (!(there.getBlock() instanceof FenceBlock)) return false;
		var toward = PipeBlock.PROPERTY_BY_DIRECTION.get(side.getOpposite());
		return there.hasProperty(toward) && there.getValue(toward);
	}

	static boolean isDoor(BlockState state) {
		return state.hasProperty(DoorBlock.HALF) && state.hasProperty(DoorBlock.HINGE)
			&& state.hasProperty(DoorBlock.FACING) && state.hasProperty(DoorBlock.OPEN);
	}
}
