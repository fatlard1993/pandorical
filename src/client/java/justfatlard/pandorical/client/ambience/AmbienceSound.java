package justfatlard.pandorical.client.ambience;

import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundSource;
import org.jspecify.annotations.Nullable;

/**
 * A sound the ambience or the inventory sounds played: vanilla's sound, but not vanilla's event.
 * Its subtitle is its own strand's, or none; never the borrowed sound's, which would say a parrot
 * talked when it was birdsong, or a warden's heart beat when it was the player's own.
 */
public interface AmbienceSound {
    @Nullable Component subtitle();

    /** One sound, played once. */
    final class Once extends SimpleSoundInstance implements AmbienceSound {
        private final @Nullable Component subtitle;

        Once(@Nullable Component subtitle, Identifier sound, SoundSource source, float volume, float pitch, int delay,
             Attenuation attenuation, double x, double y, double z, boolean relative) {
            super(sound, source, volume, pitch, net.minecraft.client.resources.sounds.SoundInstance.createUnseededRandom(), false, delay, attenuation, x, y, z, relative);
            this.subtitle = subtitle;
        }

        @Override
        public @Nullable Component subtitle() {
            return subtitle;
        }
    }
}
