package justfatlard.pandorical.mixin;

import justfatlard.pandorical.api.PandoricalApi;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.raid.Raid;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A raid's horn carries past the 64 blocks the game sends it: a village nearby is being raided. */
@Mixin(Raid.class)
public abstract class FarRaidHornMixin {
	@Inject(method = "playSound", at = @At("HEAD"))
	private void pandorical$heardFar(ServerLevel level, BlockPos at, CallbackInfo ci) {
		PandoricalApi.playFar(level, Vec3.atCenterOf(at), Identifier.withDefaultNamespace("event.raid.horn"), 1.0F, 64, 256);
	}
}
