package justfatlard.pandorical.mixin;

import justfatlard.pandorical.api.PandoricalApi;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ServerExplosion;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** An explosion is heard further than the game sends it: a creeper over the hill, TNT across the valley. */
@Mixin(ServerExplosion.class)
public abstract class FarExplosionMixin {
	@Shadow
	public abstract ServerLevel level();

	@Shadow
	public abstract Vec3 center();

	@Shadow
	public abstract float radius();

	@Inject(method = "explode", at = @At("HEAD"))
	private void pandorical$heardFar(CallbackInfoReturnable<Integer> cir) {
		// A small pop carries less: a creeper (3) to the full distance, a firework's spark barely.
		if (radius() < 1.5F) return;
		PandoricalApi.playFar(level(), center(), Identifier.withDefaultNamespace("entity.generic.explode"),
			Math.min(1.0F, radius() / 4.0F), 64, 64 + radius() * 48);
	}
}
