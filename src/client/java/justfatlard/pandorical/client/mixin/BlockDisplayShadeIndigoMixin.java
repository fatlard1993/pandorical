package justfatlard.pandorical.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import justfatlard.pandorical.client.renderer.PlacedShadeConsumer;
import net.fabricmc.fabric.impl.client.indigo.renderer.mesh.MutableQuadViewImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Fabric's renderer writes a block model's quads a vertex at a time, so the buffer shading a block
 * display cannot see that a quad's model fixes the direction it is shaded as (a plant's cross, a
 * vine, a ladder: the old "shade": false). It is told here, quad by quad. Fabric's renderer is an
 * implementation detail of Fabric API: where it is missing or has changed, this is left out and such
 * a quad is shaded by the way it faces instead, which is the only difference it makes.
 */
@Pseudo
@Mixin(targets = "net.fabricmc.fabric.impl.client.indigo.renderer.render.ExtendedBlockModelFeatureRenderer")
public abstract class BlockDisplayShadeIndigoMixin {
	@WrapOperation(method = "bufferQuad", require = 0,
		at = @At(value = "INVOKE",
			target = "Lnet/fabricmc/fabric/impl/client/indigo/renderer/mesh/MutableQuadViewImpl;buffer(ILcom/mojang/blaze3d/vertex/PoseStack$Pose;Lcom/mojang/blaze3d/vertex/VertexConsumer;)V"))
	private void pandorical$fixedShade(MutableQuadViewImpl quad, int overlayCoords, PoseStack.Pose pose, VertexConsumer buffer,
			Operation<Void> original) {
		if (!(buffer instanceof PlacedShadeConsumer shading)) {
			original.call(quad, overlayCoords, pose, buffer);
			return;
		}
		shading.fix(quad.shadeDirectionOverride());
		try {
			original.call(quad, overlayCoords, pose, buffer);
		} finally {
			shading.fix(null);
		}
	}
}
