package justfatlard.pandorical.client.mixin;

import justfatlard.pandorical.client.entitymodel.Inhabited;
import net.minecraft.client.Camera;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A player who is being a mob can always see from outside it, however low it is and whatever is behind it. */
@Mixin(Camera.class)
public abstract class InhabitedCameraMixin {
	@Shadow private Vec3 position;
	@Shadow private boolean detached;
	@Shadow protected abstract void setPosition(Vec3 position);

	@Inject(method = "alignWithEntity", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;getMaxZoom(F)F"))
	private void pandorical$offTheGround(float partialTicks, CallbackInfo info) {
		Vec3 from = Inhabited.lookedAtFrom(position);
		if (from != position) setPosition(from);
	}

	@Inject(method = "alignWithEntity", at = @At("TAIL"))
	private void pandorical$clearOfIt(float partialTicks, CallbackInfo info) {
		Inhabited.viewedFrom(position, detached);
	}
}
