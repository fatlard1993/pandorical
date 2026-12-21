package justfatlard.pandorical.client.mixin;

import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.joml.Matrix4fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(BlockModelRenderState.class)
public interface BlockModelRenderStateAccessor {
	/** Null for a block drawn by a special renderer, or by nothing. */
	@Accessor("renderType") RenderType pandorical$renderType();

	@Accessor("renderType") void pandorical$setRenderType(RenderType renderType);

	@Accessor("transformation") Matrix4fc pandorical$transformation();
}
