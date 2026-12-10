package justfatlard.pandorical.client.ambience;

import net.minecraft.client.resources.sounds.SoundInstance;

/** What happens as the game starts any sound: a composed one is played as composed, a loud one may echo. */
public final class Sounding {
    private Sounding() {}

    /** On the game thread, as a sound starts: true when it was composed and played here instead. */
    public static boolean composed(SoundInstance instance) {
        Strand composed = Strands.composed(instance.getIdentifier());
        if (composed != null) {
            Ambience.compose(composed, instance);
            return true;
        }
        Echoes.heard(instance);
        return false;
    }

    /** The volume a sound was asked for at, before it starts: its own getter needs it started. */
    static float askedVolume(SoundInstance instance) {
        return instance instanceof justfatlard.pandorical.client.mixin.SoundInstanceAccessor asked ? asked.pandorical$volume() : 1.0F;
    }

    /** The pitch a sound was asked for at, before it starts. */
    static float askedPitch(SoundInstance instance) {
        return instance instanceof justfatlard.pandorical.client.mixin.SoundInstanceAccessor asked ? asked.pandorical$pitch() : 1.0F;
    }
}
