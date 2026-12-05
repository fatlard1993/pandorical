package justfatlard.pandorical.client.contextmodel;

import com.mojang.math.Quadrant;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.model.loading.v1.ExtraModelKey;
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
 * A model baked once and turned about the vertical axis as it is drawn: what a blockstate's y
 * rotation without uvlock does to it at bake, done to its quads at emit instead. A provider whose
 * models face four ways registers each file once and picks it with the facing's turn, rather than
 * baking four copies of every file; moredoor's mega doors alone were some fifty thousand baked
 * models that way.
 *
 * <p>Positions, normals and faces turn; texture coordinates stay, as without uvlock.
 */
@Environment(EnvType.CLIENT)
record Turned(BlockStateModel model, int quarters) implements BlockStateModel {

	/** A model registered once, and the quarter turn it is drawn at. */
	record Pick(ExtraModelKey<BlockStateModel> key, Quadrant turn) {
		BlockStateModel get(ContextModels.Lookup models) {
			return of(models.get(key), turn);
		}
	}

	static BlockStateModel of(BlockStateModel model, Quadrant turn) {
		int quarters = turn.shift;
		return model == null || quarters == 0 ? model : new Turned(model, quarters);
	}

	/** Clockwise seen from above, the way a blockstate's y rotation turns north to east. */
	static Direction turn(Direction side, int quarters) {
		if (side == null || side.getAxis() == Direction.Axis.Y) return side;
		for (int i = 0; i < quarters; i++) side = side.getClockWise();
		return side;
	}

	/** A point of the block, {@code x} and {@code z} from 0 to 1, turned about the block's centre. */
	static float[] turnPoint(float x, float z, int quarters) {
		float[] turned = turnVector(x - 0.5F, z - 0.5F, quarters);
		turned[0] += 0.5F;
		turned[1] += 0.5F;
		return turned;
	}

	/** A direction, a normal say, turned: a quarter takes north (0, -1) to east (1, 0). */
	static float[] turnVector(float x, float z, int quarters) {
		for (int q = 0; q < quarters; q++) {
			float was = x;
			x = -z;
			z = was;
		}
		return new float[] {x, z};
	}

	/** Turns one quad: its corners, their normals, and the faces it names. */
	static void turnQuad(MutableQuadView quad, int quarters) {
		if (quarters == 0) return;
		for (int i = 0; i < 4; i++) {
			float[] xz = turnPoint(quad.x(i), quad.z(i), quarters);
			quad.pos(i, xz[0], quad.y(i), xz[1]);
			if (quad.hasNormal(i)) {
				float[] n = turnVector(quad.normalX(i), quad.normalZ(i), quarters);
				quad.normal(i, n[0], quad.normalY(i), n[1]);
			}
		}
		quad.nominalFace(turn(quad.nominalFace(), quarters));
		quad.cullFace(turn(quad.cullFace(), quarters));
	}

	private QuadTransform transform() {
		return (MutableQuadView quad) -> {
			turnQuad(quad, quarters);
			return true;
		};
	}

	@Override
	public void emitQuads(QuadEmitter emitter, BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random, Predicate<@Nullable Direction> cullTest) {
		emitter.pushTransform(transform());
		try {
			// The model asks after its own faces; the world sees them turned.
			model.emitQuads(emitter, level, pos, state, random, side -> cullTest.test(turn(side, quarters)));
		} finally {
			emitter.popTransform();
		}
	}

	@Override
	public int materialFlags(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random) {
		return model.materialFlags(level, pos, state, random);
	}

	/** Unturned: a context model is only ever drawn through emitQuads; out of the world the block's own model is. */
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
