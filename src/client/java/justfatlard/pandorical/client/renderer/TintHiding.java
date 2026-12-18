package justfatlard.pandorical.client.renderer;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadTransform;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * Leaves out a positional block's tinted faces where its colour has no alpha, through the Fabric
 * renderer's quad emission so it holds under vanilla's renderer and Sodium's, which draws every
 * tint opaque. Which blocks are positional is only known once a server says, after models are
 * baked, so every model with a tinted face is wrapped and asks at each draw.
 */
@Environment(EnvType.CLIENT)
public final class TintHiding {
	private TintHiding() {}

	private static final QuadTransform UNTINTED_ONLY = quad -> quad.tintIndex() < 0;

	public static void init() {
		ModelLoadingPlugin.register(context -> context.modifyBlockModelAfterBake().register(
			(model, baked) -> tinted(model) ? new Hiding(model) : model));
	}

	private static boolean tinted(BlockStateModel model) {
		List<BlockStateModelPart> parts = new ArrayList<>();
		model.collectParts(RandomSource.create(42L), parts);
		for (BlockStateModelPart part : parts) {
			for (Direction side : SIDES) {
				for (BakedQuad quad : part.getQuads(side)) {
					if (quad.materialInfo().isTinted()) return true;
				}
			}
		}
		return false;
	}

	private static final Direction[] SIDES = {null, Direction.DOWN, Direction.UP, Direction.NORTH,
		Direction.SOUTH, Direction.WEST, Direction.EAST};

	private record Hiding(BlockStateModel model) implements BlockStateModel {
		@Override
		public void emitQuads(QuadEmitter emitter, BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random, Predicate<@Nullable Direction> cullTest) {
			if (!PositionalTintStore.hidesTinted(state, pos)) {
				model.emitQuads(emitter, level, pos, state, random, cullTest);
				return;
			}
			emitter.pushTransform(UNTINTED_ONLY);
			try {
				model.emitQuads(emitter, level, pos, state, random, cullTest);
			} finally {
				emitter.popTransform();
			}
		}

		@Override
		public int materialFlags(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random) {
			return model.materialFlags(level, pos, state, random);
		}

		@Override
		public void collectParts(RandomSource random, List<BlockStateModelPart> parts) {
			model.collectParts(random, parts);
		}

		@Override
		public Material.Baked particleMaterial() {
			return model.particleMaterial();
		}

		@Override
		public int materialFlags() {
			return model.materialFlags();
		}
	}
}
