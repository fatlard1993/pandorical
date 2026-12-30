package justfatlard.pandorical.client.contextmodel;

import com.google.gson.JsonParser;
import com.mojang.math.Quadrant;
import justfatlard.pandorical.Pandorical;
import justfatlard.pandorical.client.structure.StructureMeshView;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.model.loading.v1.ExtraModelKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockModelRotation;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;

import java.io.Reader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Frost creeping in from the edges of a joined sheet ({@link ConnectedFaces}) where the biome is
 * cold: along the frame in any cold biome, and thicker in the corners where it snows.
 *
 * <p>A block that frosts says which pieces it takes in {@code pandorical/connected/<block>.json} in
 * its namespace, {@code {"frost": "<namespace>:block/<name>"}}, so every glass can share one set. The
 * pieces are named as the frame's are, {@code <name>_<edge>} and {@code <name>_<edge>_faint}, and
 * {@code <name>_corner_<piece>} for a corner. Any may ship {@code _2}, {@code _3} and on, one picked
 * per block by position.
 */
@Environment(EnvType.CLIENT)
public final class Frost {
	/** How cold it is where a block stands. */
	enum Cold { NONE, COLD, SNOWY }

	/** The taigas and windswept hills are at or under this without snowing at sea level. */
	private static final float COLD_BIOME = 0.3F;

	private record Piece(Identifier set, String part, Quadrant turn) {}

	private static final Map<Block, Identifier> SETS = new HashMap<>();
	private static final Map<Piece, List<ExtraModelKey<BlockStateModel>>> KEYS = new HashMap<>();

	private Frost() {}

	static void clear() {
		SETS.clear();
		KEYS.clear();
	}

	/** Reads which pieces a block frosts with; false for one that does not. */
	static boolean read(ResourceManager resources, Block block, Identifier id) {
		Optional<Resource> described = resources.getResource(
			Identifier.fromNamespaceAndPath(id.getNamespace(), "pandorical/connected/" + id.getPath() + ".json"));
		if (described.isEmpty()) return false;
		try (Reader reader = described.get().openAsReader()) {
			var frost = JsonParser.parseReader(reader).getAsJsonObject().get("frost");
			if (frost == null) return false;
			SETS.put(block, Identifier.parse(frost.getAsString()));
			return true;
		} catch (Exception e) {
			Pandorical.LOGGER.warn("Connected faces: could not read how {} frosts", id, e);
			return false;
		}
	}

	static void want(ResourceManager resources, ContextModels.Registrar add, Block block, String part, Quadrant turn) {
		Identifier set = SETS.get(block);
		if (set == null) return;
		KEYS.computeIfAbsent(new Piece(set, part, turn), piece -> {
			var state = BlockModelRotation.get(Quadrant.fromXYZAngles(Quadrant.R0, turn, Quadrant.R0));
			List<ExtraModelKey<BlockStateModel>> variants = new ArrayList<>();
			for (int n = 1; ; n++) {
				Identifier model = set.withSuffix("_" + part + (n == 1 ? "" : "_" + n));
				if (resources.getResource(model.withPath(path -> "models/" + path + ".json")).isEmpty()) break;
				variants.add(add.add(model, state));
			}
			return variants;
		});
	}

	/** Whether glass aboard a structure would change its look with the biome. */
	public static boolean canCover(Block block) {
		return SETS.containsKey(block);
	}

	/**
	 * How cold it is for this block. None where no daylight reaches it, so a window deep in a base
	 * under the snow stays clear, and none on the glass of a build drawn small, which frost that
	 * size would cover.
	 */
	static Cold at(Block block, BlockAndTintGetter level, BlockPos pos) {
		if (!SETS.containsKey(block) || !level.hasBiomes()) return Cold.NONE;
		if (level instanceof StructureMeshView view && view.small()) return Cold.NONE;
		ClientLevel world = Minecraft.getInstance().level;
		if (world == null) return Cold.NONE;
		Holder<Biome> biome = level.getBiomeFabric(pos);
		if (biome == null) return Cold.NONE;
		BlockPos stands = level instanceof StructureMeshView view ? view.world(pos) : pos;
		Cold cold = biome.value().coldEnoughToSnow(stands, world.getSeaLevel()) ? Cold.SNOWY
			: biome.value().getBaseTemperature() <= COLD_BIOME ? Cold.COLD : Cold.NONE;
		return cold != Cold.NONE && daylit(level, pos) ? cold : Cold.NONE;
	}

	private static boolean daylit(BlockAndTintGetter level, BlockPos pos) {
		if (level.getBrightness(LightLayer.SKY, pos) > 0) return true;
		for (Direction side : Direction.values()) {
			if (level.getBrightness(LightLayer.SKY, pos.relative(side)) > 0) return true;
		}
		return false;
	}

	static void add(ContextModels.Lookup models, List<BlockStateModel> pieces, Block block, BlockPos pos, String part, Quadrant turn) {
		List<ExtraModelKey<BlockStateModel>> variants = KEYS.get(new Piece(SETS.get(block), part, turn));
		if (variants == null || variants.isEmpty()) return;
		BlockStateModel model = models.get(variants.get(Math.floorMod((int) (Mth.getSeed(pos) >>> 16), variants.size())));
		if (model != null) pieces.add(model);
	}
}
