package justfatlard.pandorical.client.contextmodel;

import justfatlard.pandorical.client.cells.CellsView;
import justfatlard.pandorical.client.structure.StructureMeshView;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.model.loading.v1.ExtraModelKey;
import net.fabricmc.fabric.api.client.model.loading.v1.FabricModelManager;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.model.loading.v1.PreparableModelLoadingPlugin;
import net.fabricmc.fabric.api.client.model.loading.v1.SimpleUnbakedExtraModel;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.fabric.api.util.TriState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockModelRotation;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.block.dispatch.ModelState;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;

/**
 * Models chosen by a block's neighbours. A block some provider covers has its model wrapped, and
 * the wrapper picks when it is drawn, through the Fabric renderer's world-aware quad emission, so
 * it holds under any renderer that implements it, vanilla's and Sodium's alike. Providers register
 * only models that exist.
 */
@Environment(EnvType.CLIENT)
public final class ContextModels {
	private ContextModels() {}

	public interface Provider {
		void scan(ResourceManager resources, Registrar add);

		/** Whether this provider may ever pick for the block; only those blocks are wrapped. */
		boolean covers(Block block);

		/** Null leaves the block's own model. */
		BlockStateModel pick(BlockState state, BlockAndTintGetter level, BlockPos pos, Lookup models);
	}

	public interface Registrar {
		ExtraModelKey<BlockStateModel> add(Identifier model);

		ExtraModelKey<BlockStateModel> add(Identifier model, ModelState state);
	}

	public interface Lookup {
		BlockStateModel get(ExtraModelKey<BlockStateModel> key);
	}

	record Wanted(ExtraModelKey<BlockStateModel> key, Identifier model, ModelState state) {}

	/**
	 * What every provider's scan asks for, one key per model and state however many times it is
	 * asked: a provider that draws one model at four turns asks four times, and each key is a model
	 * baked.
	 */
	static final class Collecting implements Registrar {
		final List<Wanted> wanted = new ArrayList<>();
		private final Map<List<Object>, ExtraModelKey<BlockStateModel>> keys = new HashMap<>();

		@Override
		public ExtraModelKey<BlockStateModel> add(Identifier model) {
			return add(model, BlockModelRotation.IDENTITY);
		}

		@Override
		public ExtraModelKey<BlockStateModel> add(Identifier model, ModelState state) {
			return keys.computeIfAbsent(List.of(model, state), unused -> {
				ExtraModelKey<BlockStateModel> key = ExtraModelKey.create(() -> model + "@" + state);
				wanted.add(new Wanted(key, model, state));
				return key;
			});
		}
	}

	/** What the scans found: the models to load, and the blocks some provider draws by context. */
	private record Scanned(List<Wanted> wanted, Set<Block> covered) {}

	private static final List<Provider> PROVIDERS = new ArrayList<>();
	public static void register(Provider provider) {
		PROVIDERS.add(provider);
	}

	public static void init() {
		PreparableModelLoadingPlugin.register(
			(shared, executor) -> CompletableFuture.supplyAsync(() -> {
				Collecting registrar = new Collecting();
				for (Provider provider : PROVIDERS) provider.scan(shared.resourceManager(), registrar);
				List<Wanted> wanted = registrar.wanted;
				// Asked once per block here rather than once per state at bake: a provider's
				// answer can cost a walk of everything it scanned, and there are far more states.
				Set<Block> covered = Collections.newSetFromMap(new IdentityHashMap<>());
				repainted = Repainted.scan(shared.resourceManager());
				covered.addAll(repainted);
				shaded = Repainted.named(shared.resourceManager(), "pandorical/shaded");
				covered.addAll(shaded);
				if (!wanted.isEmpty()) {
					for (Block block : BuiltInRegistries.BLOCK) {
						for (Provider provider : PROVIDERS) {
							if (provider.covers(block)) {
								covered.add(block);
								break;
							}
						}
					}
				}
				return new Scanned(wanted, covered);
			}, executor),
			(scanned, context) -> {
				List<Wanted> wanted = scanned.wanted();
				Set<Block> covered = scanned.covered();
				for (Wanted w : wanted) {
					context.addModel(w.key(), SimpleUnbakedExtraModel.blockStateModel(w.model(), w.state()));
				}
				if (covered.isEmpty()) return;
				context.modifyBlockModelAfterBake().register((model, baked) -> {
					return covered.contains(baked.state().getBlock()) ? new Contextual(model) : model;
				});
			});
	}

	/**
	 * A level for a block drawn apart from its neighbours and lit where it is drawn: a block of a
	 * structure, a cell of a build. A model is picked against the neighbours it names, at its place
	 * among them.
	 */
	public interface Displaced {
		BlockAndTintGetter neighbours();

		BlockPos at();
	}

	/** What a block drawn against the empty level stands among, while {@link #drawAmong} runs. */
	private static final ThreadLocal<@Nullable Displaced> AMONG = new ThreadLocal<>();

	/**
	 * Draws with a block drawn against the empty level standing among these neighbours: a block
	 * item's model is emitted against nothing, so a build drawn as an item says where each cell is.
	 */
	public static void drawAmong(Displaced cell, Runnable draw) {
		Displaced was = AMONG.get();
		AMONG.set(cell);
		try {
			draw.run();
		} finally {
			AMONG.set(was);
		}
	}

	/**
	 * The model a block's neighbours pick, for a renderer that draws a model by its parts rather
	 * than through the Fabric renderer: vanilla's block renderer, which a structure's mesh is baked
	 * with, never asks a wrapped model to pick. A pick made of pieces that are turned or cut is
	 * drawn right only through the Fabric renderer, so there the block keeps its own model.
	 */
	public static BlockStateModel resolve(BlockStateModel model, BlockState state, BlockAndTintGetter level, BlockPos pos) {
		if (!(model instanceof Contextual contextual)) return model;
		BlockStateModel picked = pick(contextual.own(), state, level, pos);
		return drawnByParts(picked) ? picked : contextual.own();
	}

	private static boolean drawnByParts(BlockStateModel model) {
		if (model instanceof Turned || model instanceof Sliced) return false;
		if (model instanceof Assembled assembled) {
			for (BlockStateModel piece : assembled.pieces()) if (!drawnByParts(piece)) return false;
		}
		return true;
	}

	/** The blocks that take a look from the server; read by the chunk builders, replaced whole on a reload. */
	private static volatile Set<Block> repainted = Set.of();

	/**
	 * The blocks that give off light and are smoothly shaded all the same, where their models are. The
	 * game draws every face of a block that glows flat, which is right for a torch and wrong for
	 * the plain slab it stands on when both are one block.
	 */
	private static volatile Set<Block> shaded = Set.of();

	/** Whether a look sent for this block would change how it is drawn. */
	public static boolean repaints(BlockState state) {
		return repainted.contains(state.getBlock());
	}

	private static boolean inWorld(BlockAndTintGetter level) {
		return level != BlockAndTintGetter.EMPTY && !(level instanceof Displaced) && !(level instanceof CellsView) && !(level instanceof StructureMeshView);
	}

	private static BlockStateModel pick(BlockStateModel own, BlockState state, BlockAndTintGetter level, BlockPos pos) {
		Displaced among = level instanceof Displaced displaced ? displaced : level == BlockAndTintGetter.EMPTY ? AMONG.get() : null;
		if (among != null) {
			level = among.neighbours();
			pos = among.at();
		}
		Lookup lookup = key -> ((FabricModelManager) Minecraft.getInstance().getModelManager()).getModel(key);
		for (Provider provider : PROVIDERS) {
			BlockStateModel chosen = provider.pick(state, level, pos, lookup);
			if (chosen != null) {
				own = chosen;
				break;
			}
		}
		// A look is for a place in the world, which a block of a structure or a build is not at.
		return among == null && inWorld(level) && repaints(state) ? Repainted.of(own, pos) : own;
	}

	/** A block's own model wherever no provider picks another; out of the world, its own unless drawn among neighbours. */
	private record Contextual(BlockStateModel own) implements BlockStateModel {
		@Override
		public void emitQuads(QuadEmitter emitter, BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random, Predicate<@Nullable Direction> cullTest) {
			BlockStateModel drawn = pick(own, state, level, pos);
			if (!shaded.contains(state.getBlock())) {
				drawn.emitQuads(emitter, level, pos, state, random, cullTest);
				return;
			}
			emitter.pushTransform(quad -> {
				if (quad.ambientOcclusion() == TriState.DEFAULT) quad.ambientOcclusion(TriState.TRUE);
				return true;
			});
			try {
				drawn.emitQuads(emitter, level, pos, state, random, cullTest);
			} finally {
				emitter.popTransform();
			}
		}

		@Override
		public Material.Baked particleMaterial(BlockAndTintGetter level, BlockPos pos, BlockState state) {
			return (inWorld(level) && repaints(state) ? Repainted.of(own, pos) : own).particleMaterial(level, pos, state);
		}

		@Override
		public int materialFlags(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random) {
			return pick(own, state, level, pos).materialFlags(level, pos, state, random);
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
}
