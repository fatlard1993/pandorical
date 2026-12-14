package justfatlard.pandorical.client.render;

import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.Predicate;

/**
 * A leaf-to-leaf face is culled only when the far leaf is walled in on all six sides, so a canopy
 * keeps a one-block shell; culling every such face shows daylight through its gaps.
 *
 * <p>Applied by wrapping every leaf model and dropping such faces as the Fabric renderer asks it
 * for its quads, the one path vanilla's chunk builder and Sodium's both take; Sodium never calls
 * vanilla's {@code ModelBlockRenderer.shouldRenderFace}.
 */
public final class LeafCulling {
	private LeafCulling() {}

	private static volatile boolean enforcedByServer = false;

	/** More Culling culls leaves more ways than this, so with it installed the job is left to it. */
	public static void init() {
		if (FabricLoader.getInstance().isModLoaded("moreculling")) return;
		ModelLoadingPlugin.register(context -> context.modifyBlockModelAfterBake().register((model, baked) ->
			baked.state().getBlock() instanceof LeavesBlock ? new Culled(model) : model));
	}

	public static void setEnforced(boolean enforced) {
		boolean was = enabled();
		enforcedByServer = enforced;
		if (enabled() != was) rebuildChunks();
	}

	public static void onDisconnect() {
		enforcedByServer = false;
	}

	public static boolean enabled() {
		return enforcedByServer || RenderSettings.cullLeaves();
	}

	/** Chunks already built while the server's word was on its way are built again with it. */
	private static void rebuildChunks() {
		Minecraft client = Minecraft.getInstance();
		if (client.level != null) client.levelRenderer.resetLevelRenderData();
	}

	public static boolean isBuriedLeafFace(BlockGetter level, BlockState state, BlockPos neighbourPos) {
		if (!enabled()) return false;
		if (!(state.getBlock() instanceof LeavesBlock)) return false;

		BlockState neighbour = level.getBlockState(neighbourPos);
		if (!(neighbour.getBlock() instanceof LeavesBlock)) return false;

		return isWalledIn(level, neighbourPos);
	}

	private static boolean isWalledIn(BlockGetter level, BlockPos pos) {
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

		for (Direction direction : Direction.values()) {
			BlockState side = level.getBlockState(cursor.setWithOffset(pos, direction));
			if (side.getBlock() instanceof LeavesBlock) continue;
			if (side.isSolidRender()) continue;
			return false;
		}
		return true;
	}

	/** A leaf's own model, less the faces it turns towards a buried leaf. */
	record Culled(BlockStateModel own) implements BlockStateModel {
		@Override
		public void emitQuads(QuadEmitter emitter, BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random, Predicate<@Nullable Direction> cullTest) {
			if (!enabled()) {
				own.emitQuads(emitter, level, pos, state, random, cullTest);
				return;
			}
			BlockPos.MutableBlockPos neighbour = new BlockPos.MutableBlockPos();
			emitter.pushTransform(quad -> {
				Direction face = quad.cullFace();
				return face == null || !isBuriedLeafFace(level, state, neighbour.setWithOffset(pos, face));
			});
			try {
				own.emitQuads(emitter, level, pos, state, random, cullTest);
			} finally {
				emitter.popTransform();
			}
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
}
