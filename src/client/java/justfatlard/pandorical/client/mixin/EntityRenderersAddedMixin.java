package justfatlard.pandorical.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import justfatlard.pandorical.client.renderer.ClientEntityRendererRegistry;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.world.entity.EntityType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Map;

/** The renderers the server named at join, which the frozen client registry cannot take. */
@Mixin(EntityRenderers.class)
public abstract class EntityRenderersAddedMixin {
	@ModifyReturnValue(method = "createEntityRenderers", at = @At("RETURN"))
	private static Map<EntityType<?>, EntityRenderer<?, ?>> pandorical$added(Map<EntityType<?>, EntityRenderer<?, ?>> built,
			@Local(argsOnly = true) EntityRendererProvider.Context context) {
		return ClientEntityRendererRegistry.withAdded(built, context);
	}
}
