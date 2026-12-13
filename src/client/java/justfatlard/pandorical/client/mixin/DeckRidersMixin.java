package justfatlard.pandorical.client.mixin;

import justfatlard.pandorical.client.content.DeckRiderInterpolationHandler;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.InterpolationHandler;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Other players and mobs on a walkable deck are drawn on it; see {@link DeckRiderInterpolationHandler}.
 * Only on the client: the integrated server's entities keep the tracker vanilla gives them.
 */
@Mixin(LivingEntity.class)
public abstract class DeckRidersMixin {

	@Inject(method = "createInterpolationHandler", at = @At("RETURN"), cancellable = true)
	private void pandorical$rideDeck(CallbackInfoReturnable<InterpolationHandler> cir) {
		LivingEntity self = (LivingEntity) (Object) this;
		if (self.level().isClientSide() && !(self instanceof LocalPlayer)) {
			cir.setReturnValue(new DeckRiderInterpolationHandler(self, cir.getReturnValue()));
		}
	}
}
