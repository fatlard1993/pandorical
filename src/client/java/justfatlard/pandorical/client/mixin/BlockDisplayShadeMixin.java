package justfatlard.pandorical.client.mixin;

import justfatlard.pandorical.client.renderer.PlacedShade;
import net.minecraft.client.renderer.entity.DisplayRenderer;
import net.minecraft.client.renderer.entity.state.BlockDisplayEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.world.entity.Display;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A block display's block is drawn with the world's block shader rather than the item one, in a
 * render type of Pandorical's own that {@link BlockDisplayShadeBufferMixin} knows to shade as a
 * placed block is shaded. See {@link PlacedShade}.
 */
@Mixin(DisplayRenderer.BlockDisplayRenderer.class)
public abstract class BlockDisplayShadeMixin {
	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Display$BlockDisplay;Lnet/minecraft/client/renderer/entity/state/BlockDisplayEntityRenderState;F)V",
		at = @At("TAIL"))
	private void pandorical$shadeAsPlaced(Display.BlockDisplay display, BlockDisplayEntityRenderState state, float partialTick, CallbackInfo ci) {
		BlockModelRenderStateAccessor model = (BlockModelRenderStateAccessor) state.blockModel;
		RenderType chosen = model.pandorical$renderType();
		if (chosen != null) model.pandorical$setRenderType(PlacedShade.forDisplay(chosen));
	}
}
