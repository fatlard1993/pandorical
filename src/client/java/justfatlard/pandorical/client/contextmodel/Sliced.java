package justfatlard.pandorical.client.contextmodel;

import com.mojang.math.Quadrant;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.MutableQuadView;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadTransform;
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
 * A framed model fitted to its place as it is drawn: a piece with its whole frame baked once,
 * cut along an axis where the frame meets the middle. A side of the frame the place does not keep
 * is dropped, and the middle stretched over the room it leaves, texture coordinates kept, which is
 * what a sheet's interior stretched across a wider span always was. Then the piece is turned as
 * {@link Turned} turns one. One door body serves every leaf of a bank this way, where a whole
 * model per position took dozens.
 *
 * <p>A quad belongs to the part its middle lies in, and one lying in the plane of a cut belongs to
 * the frame, so a frame's inner face goes with it. A piece cut this way must not have a quad
 * straddling a cut.
 */
@Environment(EnvType.CLIENT)
record Sliced(BlockStateModel model, List<Cut> cuts, int quarters) implements BlockStateModel {

	/**
	 * One axis of the model, in its own frame before any turn, cut at {@code low} and {@code high}
	 * (0 to 1): the frame below {@code low} is kept or not, the frame above {@code high} the same,
	 * and the middle runs from {@code low} to {@code high} with both kept and out to the block's
	 * edge on a side without.
	 */
	record Cut(Direction.Axis axis, float low, float high, boolean keepLow, boolean keepHigh) {
		private static final float EPSILON = 1.0E-4F;

		/** -1 for the low frame, 1 for the high, 0 for the middle, by where a quad's middle lies. */
		int part(float middle) {
			if (middle <= low + EPSILON) return -1;
			if (middle >= high - EPSILON) return 1;
			return 0;
		}

		boolean keeps(int part) {
			return part < 0 ? keepLow : part > 0 ? keepHigh : true;
		}

		/** Where a point of the middle is drawn. */
		float stretch(float at) {
			float from = keepLow ? low : 0.0F;
			float to = keepHigh ? high : 1.0F;
			return from + (at - low) * (to - from) / (high - low);
		}
	}

	static BlockStateModel of(BlockStateModel model, Quadrant turn, Cut... cuts) {
		return model == null ? null : new Sliced(model, List.of(cuts), turn.shift);
	}

	private QuadTransform transform() {
		return (MutableQuadView quad) -> {
			for (Cut cut : cuts) {
				int axis = cut.axis().ordinal();
				float middle = 0.0F;
				for (int i = 0; i < 4; i++) middle += quad.posByIndex(i, axis);
				int part = cut.part(middle / 4.0F);
				if (!cut.keeps(part)) return false;
				if (part != 0) continue;
				for (int i = 0; i < 4; i++) {
					float x = quad.x(i), y = quad.y(i), z = quad.z(i);
					switch (cut.axis()) {
						case X -> x = cut.stretch(x);
						case Y -> y = cut.stretch(y);
						case Z -> z = cut.stretch(z);
					}
					quad.pos(i, x, y, z);
				}
			}
			// Cut in the model's own frame, then turned: one transform, so no renderer's order of
			// nested transforms can put the turn first.
			Turned.turnQuad(quad, quarters);
			return true;
		};
	}

	@Override
	public void emitQuads(QuadEmitter emitter, BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random, Predicate<@Nullable Direction> cullTest) {
		emitter.pushTransform(transform());
		try {
			model.emitQuads(emitter, level, pos, state, random, side -> cullTest.test(Turned.turn(side, quarters)));
		} finally {
			emitter.popTransform();
		}
	}

	@Override
	public int materialFlags(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random) {
		return model.materialFlags(level, pos, state, random);
	}

	/** Uncut and unturned: a context model is only ever drawn through emitQuads. */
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
