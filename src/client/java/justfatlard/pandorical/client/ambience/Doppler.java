package justfatlard.pandorical.client.ambience;

import com.mojang.blaze3d.audio.Channel;
import justfatlard.pandorical.client.mixin.ChannelAccessor;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.lwjgl.openal.AL10;

/**
 * Sounds bend as they pass: OpenAL shifts a sound's pitch by how fast it and the listener close or
 * part, once it is told how fast each moves, which the game never tells it. A moving sound has its
 * place set every tick, so its speed is how far it went in one; the listener's is how far the camera
 * went between frames, smoothed.
 */
public final class Doppler {
    private Doppler() {}

    /** Gentler than the real thing: a minecart going by shouldn't sound like a siren. */
    private static final float FACTOR = 0.6F;
    /** Faster than this in a tick or a frame is a teleport, not a speed. */
    private static final double FASTEST = 80.0;
    private static final double SMOOTHING = 0.3;
    private static final int TICKS_A_SECOND = 20;

    /** Set on the game thread each tick, read on the sound thread. */
    static volatile boolean on;

    // Sound thread only.
    private static @Nullable Vec3 listenerWas;
    private static long listenerAt;
    private static Vec3 listenerVelocity = Vec3.ZERO;
    private static float factorSet = -1.0F;

    /** On the sound thread, as the listener is placed: its velocity, and whether sounds bend at all. */
    public static void listener(Vec3 at) {
        // Placed even when the sound device never opened, with nothing to tell.
        if (org.lwjgl.openal.ALC10.alcGetCurrentContext() == 0) return;
        float factor = on ? FACTOR : 0.0F;
        if (factor != factorSet) {
            factorSet = factor;
            AL10.alDopplerFactor(factor);
        }
        long now = System.nanoTime();
        Vec3 velocity = Vec3.ZERO;
        if (on && listenerWas != null) {
            double seconds = (now - listenerAt) / 1.0e9;
            // A long gap is a pause or a menu, which moves nothing.
            if (seconds > 0.0 && seconds < 0.5) {
                Vec3 raw = at.subtract(listenerWas).scale(1.0 / seconds);
                velocity = listenerVelocity.lerp(raw.length() > FASTEST ? Vec3.ZERO : raw, SMOOTHING);
            }
        }
        listenerWas = at;
        listenerAt = now;
        if (!velocity.equals(listenerVelocity)) {
            listenerVelocity = velocity;
            AL10.alListener3f(AL10.AL_VELOCITY, (float) velocity.x, (float) velocity.y, (float) velocity.z);
        }
    }

    /** On the sound thread, as a playing sound is moved: its velocity from where it was a tick ago. */
    public static void moved(Channel channel, @Nullable Vec3 was, Vec3 now) {
        if (!on || was == null) return;
        Vec3 velocity = now.subtract(was).scale(TICKS_A_SECOND);
        if (velocity.length() > FASTEST) velocity = Vec3.ZERO;
        AL10.alSource3f(((ChannelAccessor) channel).pandorical$source(), AL10.AL_VELOCITY, (float) velocity.x, (float) velocity.y, (float) velocity.z);
    }
}
