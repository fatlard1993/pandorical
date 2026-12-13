package justfatlard.pandorical.client.mixin;

import java.util.List;

import it.unimi.dsi.fastutil.ints.IntList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.entity.DisplayRenderer;
import net.minecraft.client.renderer.entity.state.BlockDisplayEntityRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Display;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A block display is coloured as its block would be standing where the display stands. The game
 * colours a display's block as if it stood nowhere, so leaves, grass and water take the plain
 * default colour rather than the biome's: a tree felled as block displays fell in the default green
 * and turned the swamp's colour only as it landed. A colour that needs no place (a birch's, a
 * spruce's) comes out the same either way, and an untinted block has no layers to colour.
 */
@Mixin(DisplayRenderer.BlockDisplayRenderer.class)
public abstract class BlockDisplayTintMixin {
	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Display$BlockDisplay;Lnet/minecraft/client/renderer/entity/state/BlockDisplayEntityRenderState;F)V",
		at = @At("TAIL"))
	private void pandorical$tintInWorld(Display.BlockDisplay display, BlockDisplayEntityRenderState state, float partialTick, CallbackInfo ci) {
		IntList tints = state.blockModel.tintLayers();
		if (tints.isEmpty() || display.blockRenderState() == null) return;
		if (!(display.level() instanceof BlockAndTintGetter level)) return;
		BlockState block = display.blockRenderState().blockState();
		List<BlockTintSource> sources = Minecraft.getInstance().getBlockColors().getTintSources(block);
		// The layers are these sources' colours, in order; anything else was set by someone else, and is left alone.
		if (sources.size() != tints.size()) return;
		BlockPos at = display.blockPosition();
		for (int i = 0; i < sources.size(); i++) tints.set(i, sources.get(i).colorInWorld(block, level, at));
	}
}
