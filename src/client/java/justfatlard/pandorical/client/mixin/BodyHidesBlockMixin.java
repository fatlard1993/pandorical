package justfatlard.pandorical.client.mixin;

import justfatlard.pandorical.client.body.Ragdolls;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A block a figure is drawn in place of, or that a body has yet to uncover, is not drawn itself. */
@Mixin(BlockEntityRenderDispatcher.class)
public abstract class BodyHidesBlockMixin {
	@Inject(method = "tryExtractRenderState", at = @At("HEAD"), cancellable = true)
	private void pandorical$covered(BlockEntity blockEntity, float partialTicks, ModelFeatureRenderer.CrumblingOverlay breaking, boolean global,
			CallbackInfoReturnable<BlockEntityRenderState> cir) {
		if (Ragdolls.covered(blockEntity.getLevel(), blockEntity.getBlockPos())) cir.setReturnValue(null);
	}
}
