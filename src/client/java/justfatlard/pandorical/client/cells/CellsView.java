package justfatlard.pandorical.client.cells;

import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.CardinalLighting;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import org.jspecify.annotations.Nullable;

/**
 * A build's cells as blocks beside one another, for baking it with what it does to itself alone:
 * no light falls on it, no side of it is darker for the way it faces, and it takes no tint, since
 * all three are the world's to give where each copy of it stands.
 */
public final class CellsView implements BlockAndTintGetter {
	private static final CardinalLighting EVEN = new CardinalLighting(1, 1, 1, 1, 1, 1);
	private static final BlockState AIR = Blocks.AIR.defaultBlockState();

	private final BlockState[] grid;
	private final int n, height;

	CellsView(BlockState[] grid, int n, int height) {
		this.grid = grid;
		this.n = n;
		this.height = height;
	}

	BlockState at(int x, int y, int z) {
		if (x < 0 || y < 0 || z < 0 || x >= n || y >= height || z >= n) return AIR;
		return grid[(y * n + z) * n + x];
	}

	@Override
	public BlockState getBlockState(BlockPos pos) {
		return at(pos.getX(), pos.getY(), pos.getZ());
	}

	@Override
	public FluidState getFluidState(BlockPos pos) {
		return getBlockState(pos).getFluidState();
	}

	@Override
	public @Nullable BlockEntity getBlockEntity(BlockPos pos) {
		return null;
	}

	@Override
	public int getHeight() {
		return height;
	}

	@Override
	public int getMinY() {
		return 0;
	}

	@Override
	public LevelLightEngine getLightEngine() {
		return LevelLightEngine.EMPTY;
	}

	@Override
	public int getBrightness(LightLayer layer, BlockPos pos) {
		return 0;
	}

	@Override
	public int getRawBrightness(BlockPos pos, int darkening) {
		return 0;
	}

	@Override
	public boolean canSeeSky(BlockPos pos) {
		return false;
	}

	@Override
	public CardinalLighting cardinalLighting() {
		return EVEN;
	}

	@Override
	public int getBlockTint(BlockPos pos, ColorResolver color) {
		return -1;
	}
}
