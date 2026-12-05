package justfatlard.pandorical.client.contextmodel;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.Predicate;

/**
 * Pieces drawn in order, so a piece laid over the same face as an earlier one lands on top of it.
 * Each piece draws itself, so one that is turned or cut ({@link Turned}, {@link Sliced}) is drawn
 * turned or cut.
 */
@Environment(EnvType.CLIENT)
record Assembled(List<BlockStateModel> pieces) implements BlockStateModel {
	@Override
	public void emitQuads(QuadEmitter emitter, BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random, Predicate<@Nullable Direction> cullTest) {
		for (BlockStateModel piece : pieces) piece.emitQuads(emitter, level, pos, state, random, cullTest);
	}

	@Override
	public int materialFlags(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random) {
		int flags = 0;
		for (BlockStateModel piece : pieces) flags |= piece.materialFlags(level, pos, state, random);
		return flags;
	}

	/** Uncut and unturned: a context model is only ever drawn through emitQuads. */
	@Override
	public void collectParts(RandomSource random, List<BlockStateModelPart> parts) {
		for (BlockStateModel piece : pieces) piece.collectParts(random, parts);
	}

	@Override
	public Material.Baked particleMaterial() {
		return pieces.getFirst().particleMaterial();
	}

	@Override
	public int materialFlags() {
		int flags = 0;
		for (BlockStateModel piece : pieces) flags |= piece.materialFlags();
		return flags;
	}
}
