package justfatlard.pandorical.client.structure;

import justfatlard.pandorical.client.structure.StructureManager.RelPosKey;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.renderer.block.MovingBlockRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Map;

/**
 * A structure's blocks as the blocks beside one another, in its own coordinates, for a context
 * model picking a block's model by its neighbours when the structure is drawn block by block. Only
 * states are read; a block drawn as a build answers as air, as {@link StructureMeshView} has it.
 */
@Environment(EnvType.CLIENT)
final class Aboard extends MovingBlockRenderState {
	private final Map<RelPosKey, BlockState> blocks;
	private final Map<RelPosKey, StructureDrawing> drawings;

	Aboard(Map<RelPosKey, BlockState> blocks, Map<RelPosKey, StructureDrawing> drawings) {
		this.blocks = blocks;
		this.drawings = drawings;
	}

	@Override
	public BlockState getBlockState(BlockPos pos) {
		RelPosKey key = new RelPosKey(pos.getX(), pos.getY(), pos.getZ());
		if (!drawings.isEmpty() && drawings.containsKey(key)) return Blocks.AIR.defaultBlockState();
		return blocks.getOrDefault(key, Blocks.AIR.defaultBlockState());
	}
}
