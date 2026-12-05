package justfatlard.pandorical.client.structure;

import net.minecraft.client.color.block.BlockColors;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The game's block colours, asked in the world where each block of a structure stands rather than
 * in the structure's own coordinates, which the block renderer bakes in: a tint keyed by position
 * (paint) or by biome then reads the world under the block, as the block-by-block path does.
 */
final class WorldTints extends BlockColors {
	private final BlockColors colors;
	private final StructureMeshView view;
	private final Map<List<BlockTintSource>, List<BlockTintSource>> wrapped = new IdentityHashMap<>();

	WorldTints(BlockColors colors, StructureMeshView view) {
		this.colors = colors;
		this.view = view;
	}

	@Override
	public List<BlockTintSource> getTintSources(BlockState state) {
		return wrapped.computeIfAbsent(colors.getTintSources(state), sources -> {
			List<BlockTintSource> inWorld = new ArrayList<>(sources.size());
			for (BlockTintSource source : sources) inWorld.add(inWorld(source));
			return List.copyOf(inWorld);
		});
	}

	@Override
	public BlockTintSource getTintSource(BlockState state, int index) {
		List<BlockTintSource> sources = getTintSources(state);
		return index < sources.size() ? sources.get(index) : colors.getTintSource(state, index);
	}

	@Override
	public Set<Property<?>> getColoringProperties(Block block) {
		return colors.getColoringProperties(block);
	}

	private BlockTintSource inWorld(BlockTintSource source) {
		return new BlockTintSource() {
			@Override
			public int color(BlockState state) {
				return source.color(state);
			}

			@Override
			public int colorInWorld(BlockState state, BlockAndTintGetter level, BlockPos pos) {
				return level == view ? source.colorInWorld(state, view.worldLevel(), view.world(pos)) : source.colorInWorld(state, level, pos);
			}

			@Override
			public int colorAsTerrainParticle(BlockState state, BlockAndTintGetter level, BlockPos pos) {
				return level == view ? source.colorAsTerrainParticle(state, view.worldLevel(), view.world(pos)) : source.colorAsTerrainParticle(state, level, pos);
			}

			@Override
			public Set<Property<?>> relevantProperties() {
				return source.relevantProperties();
			}
		};
	}
}
