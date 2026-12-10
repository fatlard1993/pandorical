package justfatlard.pandorical.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import justfatlard.pandorical.client.ambience.Ambience;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Thunder rolls in from where the lightning struck: vanilla plays it at once and as loud wherever
 * the bolt lands. Here it arrives late by the distance, as vanilla's own distance delay times it,
 * and a far strike comes in quieter and lower.
 */
@Mixin(LightningBolt.class)
public abstract class DistantThunderMixin {
	/** At this near thunder is vanilla's; at this far it is as quiet and low as it gets. */
	private static final double NEAR = 48.0;
	private static final double FAR = 384.0;
	/** Vanilla's distance delay: forty blocks a second, two blocks a tick. */
	private static final double BLOCKS_PER_TICK = 2.0;

	@WrapOperation(method = "tick", at = @At(value = "INVOKE", ordinal = 0,
		target = "Lnet/minecraft/world/level/Level;playLocalSound(DDDLnet/minecraft/sounds/SoundEvent;Lnet/minecraft/sounds/SoundSource;FFZ)V"))
	private void pandorical$fromAfar(Level level, double x, double y, double z, SoundEvent sound, SoundSource source, float volume, float pitch,
	                                 boolean delay, Operation<Void> original) {
		Minecraft client = Minecraft.getInstance();
		if (!Ambience.distantThunder() || sound != SoundEvents.LIGHTNING_BOLT_THUNDER) {
			original.call(level, x, y, z, sound, source, volume, pitch, delay);
			return;
		}
		Vec3 ear = client.gameRenderer.mainCamera().position();
		double distance = ear.distanceTo(new Vec3(x, y, z));
		float far = (float) Math.clamp((distance - NEAR) / (FAR - NEAR), 0.0, 1.0);
		SoundInstance thunder = new SimpleSoundInstance(sound.location(), source, 1.0F - far * 0.6F, pitch * (1.0F - far * 0.25F),
			RandomSource.create(level.getRandom().nextLong()), false, 0, SoundInstance.Attenuation.NONE, x, y, z, false);
		int ticks = (int) (distance / BLOCKS_PER_TICK);
		if (ticks <= 0) client.getSoundManager().play(thunder);
		else client.getSoundManager().playDelayed(thunder, ticks);
	}
}
