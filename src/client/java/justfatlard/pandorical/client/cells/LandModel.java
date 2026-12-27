package justfatlard.pandorical.client.cells;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.Predicate;

/**
 * A block's own model, and over it whatever builds stand in that block ({@link LandCells}), given
 * as the Fabric renderer asks for its quads: the one path vanilla's chunk builder and Sodium's
 * both take. Every block that is not the game's own is wrapped, as which of them hold builds is
 * the server's to say, after the models are made.
 */
public record LandModel(BlockStateModel own) implements BlockStateModel {
	public static void init() {
		ModelLoadingPlugin.register(context -> context.modifyBlockModelAfterBake().register((model, baked) ->
			Identifier.DEFAULT_NAMESPACE.equals(BuiltInRegistries.BLOCK.getKey(baked.state().getBlock()).getNamespace()) ? model : new LandModel(model)));
		ClientTickEvents.END_CLIENT_TICK.register(LandCells::tick);
	}

	@Override
	public void emitQuads(QuadEmitter emitter, BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random, Predicate<@Nullable Direction> cullTest) {
		own.emitQuads(emitter, level, pos, state, random, cullTest);
		List<BakedCells> builds = LandCells.at(pos);
		if (builds != null) for (BakedCells build : builds) build.emit(emitter, level, pos);
	}

	@Override
	public int materialFlags(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random) {
		return own.materialFlags(level, pos, state, random);
	}

	@Override
	public void collectParts(RandomSource random, List<BlockStateModelPart> parts) {
		own.collectParts(random, parts);
	}

	@Override
	public Material.Baked particleMaterial() {
		return own.particleMaterial();
	}

	@Override
	public int materialFlags() {
		return own.materialFlags();
	}
}
