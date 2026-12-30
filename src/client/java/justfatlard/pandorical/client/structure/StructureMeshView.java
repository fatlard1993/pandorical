package justfatlard.pandorical.client.structure;

import justfatlard.pandorical.client.structure.StructureManager.RelPosKey;
import justfatlard.pandorical.client.structure.StructureManager.StructurePoseSnapshot;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.CardinalLighting;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import org.jspecify.annotations.Nullable;

import java.util.Map;

/**
 * A structure's blocks as the block renderer sees them while {@link StructureMesh} bakes them: in
 * the structure's own coordinates, so a block's neighbours are the blocks beside it aboard, while
 * light, sky and biome tint are read from the world where each position stands at the pose the
 * mesh is baked at. Block light near the structure's own lamps is the light it carries
 * ({@link CarriedLight}), so a mesh baked mid-voyage is not baked with the world's light blocks
 * caught mid-hop.
 *
 * <p>Anything that asks a {@code BlockAndTintGetter} for light at a position, as a mod's light
 * hook might, is given a relative position here: {@link #world} turns it into the world's. Block
 * colours are asked in the world ({@link WorldTints}). A block drawn as a build answers as air, so the faces beside it are drawn, as nothing walls it in.
 */
public final class StructureMeshView implements BlockAndTintGetter {
	/** Wide enough for any structure; nothing here is bounded by the world's height. */
	private static final int MIN_Y = -4096;
	private static final int HEIGHT = 8192;

	private final Map<RelPosKey, BlockState> blocks;
	private final Map<RelPosKey, StructureDrawing> drawings;
	private final ClientLevel level;
	private final StructurePoseSnapshot pose;
	private final double cos, sin;
	private final float scale;
	private final CarriedLight carried;
	private final BlockPos.MutableBlockPos scratch = new BlockPos.MutableBlockPos();

	StructureMeshView(Map<RelPosKey, BlockState> blocks, Map<RelPosKey, StructureDrawing> drawings, ClientLevel level,
			StructurePoseSnapshot pose, double cos, double sin, float scale, CarriedLight carried) {
		this.blocks = blocks;
		this.drawings = drawings;
		this.level = level;
		this.pose = pose;
		this.cos = cos;
		this.sin = sin;
		this.scale = scale;
		this.carried = carried;
	}

	/** Drawn smaller than the world's blocks: its blocks are the parts of one, not blocks standing together. */
	public boolean small() {
		return scale < 1.0F;
	}

	ClientLevel worldLevel() {
		return level;
	}

	/** Where this relative position stood in the world when the mesh was baked. */
	public BlockPos world(BlockPos rel) {
		BlockPos.MutableBlockPos into = new BlockPos.MutableBlockPos();
		StructureRenderer.worldBlockPos(pose, rel.getX(), rel.getY(), rel.getZ(), cos, sin, scale, into);
		return into.immutable();
	}

	private BlockPos.MutableBlockPos inWorld(BlockPos rel) {
		StructureRenderer.worldBlockPos(pose, rel.getX(), rel.getY(), rel.getZ(), cos, sin, scale, scratch);
		return scratch;
	}

	@Override
	public BlockState getBlockState(BlockPos pos) {
		RelPosKey key = new RelPosKey(pos.getX(), pos.getY(), pos.getZ());
		if (!drawings.isEmpty() && drawings.containsKey(key)) return Blocks.AIR.defaultBlockState();
		BlockState state = blocks.get(key);
		return state == null ? Blocks.AIR.defaultBlockState() : state;
	}

	@Override
	public FluidState getFluidState(BlockPos pos) {
		return getBlockState(pos).getFluidState();
	}

	@Override
	public @Nullable BlockEntity getBlockEntity(BlockPos pos) {
		return null;
	}

	@Override
	public int getHeight() {
		return HEIGHT;
	}

	@Override
	public int getMinY() {
		return MIN_Y;
	}

	@Override
	public LevelLightEngine getLightEngine() {
		// Only for callers that read the engine directly; it is the world's, so they get world
		// positions wrong. The block renderer asks through getBrightness, which is turned below.
		return level.getLightEngine();
	}

	@Override
	public int getBrightness(LightLayer layer, BlockPos pos) {
		int world = level.getBrightness(layer, inWorld(pos));
		return layer == LightLayer.BLOCK ? carried.masked(world, pos.getX(), pos.getY(), pos.getZ()) : world;
	}

	@Override
	public int getRawBrightness(BlockPos pos, int darkening) {
		return Math.max(getBrightness(LightLayer.BLOCK, pos), getBrightness(LightLayer.SKY, pos) - darkening);
	}

	@Override
	public boolean canSeeSky(BlockPos pos) {
		return level.canSeeSky(inWorld(pos));
	}

	@Override
	public CardinalLighting cardinalLighting() {
		return level.cardinalLighting();
	}

	@Override
	public int getBlockTint(BlockPos pos, ColorResolver color) {
		return level.getBlockTint(inWorld(pos).immutable(), color);
	}

	@Override
	public boolean hasBiomes() {
		return true;
	}

	@Override
	public Holder<Biome> getBiomeFabric(BlockPos pos) {
		return level.getBiome(inWorld(pos).immutable());
	}
}
