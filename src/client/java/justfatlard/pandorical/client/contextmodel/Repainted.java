package justfatlard.pandorical.client.contextmodel;

import justfatlard.pandorical.client.renderer.ChestOverlayStore;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.fabric.api.client.renderer.v1.sprite.SpriteFinder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * A block standing where the server says it wears a look ({@code ChestOverlayApi}), drawn with that
 * look's textures in place of its own. Its model, and so its facing and whether it is open, stays
 * the block's: each quad's texture is swapped for the one of the same name in the look's folder, and
 * a texture the look does not ship is left as it was.
 *
 * <p>A block takes looks when {@code pandorical/repainted/<block>.json} in its namespace exists; only
 * those are wrapped, so nothing is asked of any other block.
 */
@Environment(EnvType.CLIENT)
public record Repainted(BlockStateModel model, Identifier look) implements BlockStateModel {
	private static final String FOLDER = "pandorical/repainted";

	static Set<Block> scan(ResourceManager resources) {
		return named(resources, FOLDER);
	}

	/** The blocks with a file of their own in this folder, each under its own namespace. */
	static Set<Block> named(ResourceManager resources, String folder) {
		Set<Block> blocks = new HashSet<>();
		for (Identifier file : resources.listResources(folder, path -> path.getPath().endsWith(".json")).keySet()) {
			String path = file.getPath();
			BuiltInRegistries.BLOCK.getOptional(file.withPath(path.substring(folder.length() + 1, path.length() - ".json".length())))
				.ifPresent(blocks::add);
		}
		return blocks;
	}

	/** This model in what the block here wears, or itself where it wears nothing. */
	static BlockStateModel of(BlockStateModel model, BlockPos pos) {
		Identifier look = ChestOverlayStore.look(pos);
		return look == null ? model : new Repainted(model, look);
	}

	private static TextureAtlas atlas() {
		return Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS);
	}

	private @Nullable TextureAtlasSprite swap(TextureAtlas atlas, TextureAtlasSprite own) {
		String path = own.contents().name().getPath();
		Identifier wanted = look.withSuffix("/" + path.substring(path.lastIndexOf('/') + 1));
		TextureAtlasSprite found = atlas.getSprite(wanted);
		return found.contents().name().equals(wanted) ? found : null;
	}

	@Override
	public void emitQuads(QuadEmitter emitter, BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random, Predicate<@Nullable Direction> cullTest) {
		TextureAtlas atlas = atlas();
		SpriteFinder sprites = atlas.spriteFinder();
		emitter.pushTransform(quad -> {
			TextureAtlasSprite own = sprites.find(quad), worn = swap(atlas, own);
			if (worn == null) return true;
			float across = (worn.getU1() - worn.getU0()) / (own.getU1() - own.getU0()), down = (worn.getV1() - worn.getV0()) / (own.getV1() - own.getV0());
			for (int i = 0; i < 4; i++) {
				quad.uv(i, worn.getU0() + (quad.u(i) - own.getU0()) * across, worn.getV0() + (quad.v(i) - own.getV0()) * down);
			}
			return true;
		});
		try {
			model.emitQuads(emitter, level, pos, state, random, cullTest);
		} finally {
			emitter.popTransform();
		}
	}

	@Override
	public Material.Baked particleMaterial(BlockAndTintGetter level, BlockPos pos, BlockState state) {
		Material.Baked own = model.particleMaterial(level, pos, state);
		TextureAtlasSprite worn = swap(atlas(), own.sprite());
		return worn == null ? own : new Material.Baked(worn, own.forceTranslucent());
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
