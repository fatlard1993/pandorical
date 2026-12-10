package justfatlard.pandorical.client.mixin;

import net.minecraft.client.resources.sounds.AbstractSoundInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** A sound's volume and pitch as asked for: its getters read the sound it resolves to, which a sound not yet started hasn't. */
@Mixin(AbstractSoundInstance.class)
public interface SoundInstanceAccessor {
	@Accessor("volume")
	float pandorical$volume();

	@Accessor("pitch")
	float pandorical$pitch();
}
