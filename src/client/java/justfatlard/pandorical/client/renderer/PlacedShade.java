package justfatlard.pandorical.client.renderer;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.client.renderer.pipeline.variant.BlockRenderPipelineVariant;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.Direction;
import net.minecraft.world.level.CardinalLighting;

/**
 * A block display shaded as a placed block is, rather than as a held item is.
 *
 * <p>The game draws a block display's block the way it draws a block in the hand: through the item
 * shader, which lights each face from two fixed directions. That leaves the sides darker than a
 * placed block's (east and west about 0.5 where the world gives 0.6, north and south 0.74 against
 * 0.8, the bottom 0.4 against 0.5), so a tree felled as block displays went dark as it began to fall
 * and bright again as it landed as blocks.
 *
 * <p>So a block display's block is drawn with the world's block shader instead, the one a chunk and
 * a piston's moving block use, which lights nothing itself and takes each face's shade from its
 * vertex colour; and that colour is shaded as it is written ({@link PlacedShadeConsumer}), from the
 * normal the face has once the display's transformation and any spin have turned it. The shade is
 * the world's ({@link CardinalLighting}, the nether's included), blended between the axes for a face
 * caught between them: {@code x² · east-or-west + y² · up-or-down + z² · south-or-north}, exact on
 * each axis. A face whose model fixes its shade direction (the old "shade": false is a shade
 * direction of up) keeps that fixed shade however the display turns, as it would placed.
 *
 * <p>The render types are Pandorical's own, made as the game's moving-block ones are, so that a
 * buffer handed out for one is known to be a block display's and nothing else's.
 */
public final class PlacedShade {
	private PlacedShade() {}

	private static final RenderType CUTOUT = RenderType.create("pandorical_block_display_cutout",
		RenderSetup.nonOitBuilder(RenderPipelines.block(new RenderPipelines.BlockParameters(BlockRenderPipelineVariant.CUTOUT, null)))
			.useLightmap()
			.withTexture("Sampler0", TextureAtlas.LOCATION_BLOCKS, PlacedShade::sampler)
			.affectsCrumbling()
			.setOutline(RenderSetup.OutlineProperty.AFFECTS_OUTLINE)
			.createRenderSetup());

	private static final RenderType TRANSLUCENT = RenderType.create("pandorical_block_display_translucent",
		RenderSetup.builder(stage -> RenderPipelines.block(new RenderPipelines.BlockParameters(BlockRenderPipelineVariant.TRANSLUCENT, stage)))
			.useLightmap()
			.withTexture("Sampler0", TextureAtlas.LOCATION_BLOCKS, PlacedShade::sampler)
			.affectsCrumbling()
			.setOutline(RenderSetup.OutlineProperty.AFFECTS_OUTLINE)
			.sortOnUpload()
			.createRenderSetup());

	/** Sampled as the world samples its blocks, mipmaps and all. */
	private static com.mojang.renderpearl.api.textures.GpuSampler sampler() {
		return RenderSystem.getSamplerCache().getSampler(AddressMode.CLAMP_TO_EDGE, AddressMode.CLAMP_TO_EDGE, FilterMode.LINEAR, FilterMode.NEAREST, true);
	}

	/** The render type to draw a block display's block with, for the one the game chose. */
	public static RenderType forDisplay(RenderType chosen) {
		if (chosen == Sheets.cutoutBlockItemSheet()) return CUTOUT;
		if (chosen == Sheets.translucentBlockItemSheet()) return TRANSLUCENT;
		return chosen;
	}

	/** Whether what is drawn with this render type is a block display's block, to be shaded as placed. */
	public static boolean shades(RenderType renderType) {
		return renderType == CUTOUT || renderType == TRANSLUCENT;
	}

	/** The shades of the world being drawn: the nether's are flatter. */
	public static CardinalLighting lighting() {
		var level = Minecraft.getInstance().level;
		return level == null ? CardinalLighting.DEFAULT : level.cardinalLighting();
	}

	/** The 8-bit shade of a face whose model fixes the direction it is shaded as. */
	public static int fixed(CardinalLighting lighting, Direction direction) {
		return eightBit(lighting.byFace(direction));
	}

	/** The 8-bit shade of a face pointing along this normal, in the world's axes and of any length. */
	public static int facing(CardinalLighting lighting, float x, float y, float z) {
		float length2 = x * x + y * y + z * z;
		if (!(length2 > 0F)) return eightBit(lighting.up());
		float shade = (x * x * (x > 0 ? lighting.east() : lighting.west())
			+ y * y * (y > 0 ? lighting.up() : lighting.down())
			+ z * z * (z > 0 ? lighting.south() : lighting.north())) / length2;
		return eightBit(shade);
	}

	/** As the world's block renderer turns a shade into a brightness. */
	private static int eightBit(float shade) {
		return Math.clamp((int) Math.floor(shade * 255F), 0, 255);
	}
}
