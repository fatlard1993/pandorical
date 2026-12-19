package justfatlard.pandorical.client.item;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.renderer.block.MovingBlockRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/**
 * The showing cells of a build as the blocks beside one another, in the build's own grid, for a
 * context model picking a cell's model by its neighbours: glass joining into one sheet. Each cell
 * is drawn alone, against a level holding nothing beside it, so only states are read here; a
 * culled cell reads as air, which is never the same block as one that shows beside it.
 */
@Environment(EnvType.CLIENT)
public final class CellNeighbours extends MovingBlockRenderState {
	private final Long2ObjectOpenHashMap<BlockState> cells;

	public CellNeighbours(List<CellsItemRenderer.Cell> showing) {
		cells = new Long2ObjectOpenHashMap<>(showing.size());
		for (CellsItemRenderer.Cell cell : showing) cells.put(BlockPos.asLong(cell.x(), cell.y(), cell.z()), cell.state());
		cells.defaultReturnValue(Blocks.AIR.defaultBlockState());
	}

	@Override
	public BlockState getBlockState(BlockPos pos) {
		return cells.get(pos.asLong());
	}
}
