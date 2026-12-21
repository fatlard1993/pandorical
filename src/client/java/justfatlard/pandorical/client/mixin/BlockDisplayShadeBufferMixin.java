package justfatlard.pandorical.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.VertexConsumer;
import justfatlard.pandorical.client.renderer.PlacedShade;
import justfatlard.pandorical.client.renderer.PlacedShadeConsumer;
import net.minecraft.client.renderer.feature.RenderTypeFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A buffer handed out for a block display's block shades what is written into it as a placed block
 * is shaded. Here, where every renderer of block models gets its buffers (the game's, and Fabric's
 * own, which draws them whenever Fabric's renderer is present), rather than in any one of them. See
 * {@link PlacedShade}.
 */
@Mixin(RenderTypeFeatureRenderer.class)
public abstract class BlockDisplayShadeBufferMixin {
	@ModifyReturnValue(method = "getVertexBuilder", at = @At("RETURN"))
	private VertexConsumer pandorical$shadeAsPlaced(VertexConsumer buffer, @Local(argsOnly = true) RenderType renderType) {
		return PlacedShade.shades(renderType) ? new PlacedShadeConsumer(buffer) : buffer;
	}
}
