package justfatlard.pandorical.client.contextmodel;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.MovingBlockRenderState;
import net.minecraft.core.BlockPos;

/**
 * A block drawn alone and lit where it is drawn, its neighbours read from elsewhere: a block of a
 * structure, or a cell of a build, standing among the others.
 */
@Environment(EnvType.CLIENT)
public final class DrawnApart extends MovingBlockRenderState implements ContextModels.Displaced {
	public BlockAndTintGetter neighbours;
	public BlockPos at = BlockPos.ZERO;

	public DrawnApart(BlockAndTintGetter neighbours) {
		this.neighbours = neighbours;
	}

	@Override
	public BlockAndTintGetter neighbours() {
		return neighbours;
	}

	@Override
	public BlockPos at() {
		return at;
	}
}
