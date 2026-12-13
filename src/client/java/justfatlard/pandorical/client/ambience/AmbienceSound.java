package justfatlard.pandorical.client.ambience;

import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import org.jspecify.annotations.Nullable;

/**
 * A sound the ambience or the inventory sounds played: vanilla's sound, but not vanilla's event.
 * Its subtitle is its own strand's, or none; never the borrowed sound's, which would say a parrot
 * talked when it was birdsong. Its pitch is its own too, past vanilla's half-to-double, and it may
 * be shaped: treble or bass taken away, started partway in, cut short, swelled and faded, moved.
 */
public interface AmbienceSound {
    @Nullable Component subtitle();

    /** How the sound is shaped where vanilla cannot: null for vanilla's own. */
    default @Nullable Tone tone() {
        return null;
    }

    /**
     * @param treble the share of its treble kept, 1 all of it
     * @param bass   the share of its bass kept
     * @param start  seconds into the sound it starts at
     */
    record Tone(float treble, float bass, float start) {
        static final Tone PLAIN = new Tone(1.0F, 1.0F, 0.0F);

        boolean filtered() {
            return treble < 1.0F || bass < 1.0F;
        }
    }

    /**
     * The shape of one voice over its life, in ticks and blocks a tick: and, for one going round,
     * the radius of its circle in blocks and how far round it turns each tick, in radians.
     */
    record Shape(int length, int attack, int release, double dx, double dy, double dz, double orbit, double spin) {
        static final Shape PLAIN = new Shape(0, 0, 0, 0, 0, 0);

        Shape(int length, int attack, int release, double dx, double dy, double dz) {
            this(length, attack, release, dx, dy, dz, 0, 0);
        }
    }

    /** One sound, played once, shaped over its life. */
    final class Voice extends AbstractTickableSoundInstance implements AmbienceSound {
        private final @Nullable Component subtitle;
        private final Tone tone;
        private final Shape shape;
        private final float peak;
        private int age;
        /** The spot it sounds from, or goes round; it moves with the shape's motion. */
        private double cx, cy, cz;
        /** Blocks off it fades to nothing at, heard from the camera; 0 to sound the same anywhere. */
        private double reach;
        /** Played to this player alone, so still heard while a screen hushes the rest. */
        private boolean addressed;

        Voice(@Nullable Component subtitle, Identifier sound, SoundSource source, float volume, float pitch, int delay,
              Attenuation attenuation, double x, double y, double z, boolean relative, Tone tone, Shape shape) {
            super(SoundEvent.createVariableRangeEvent(sound), source, SoundInstance.createUnseededRandom());
            this.subtitle = subtitle;
            this.tone = tone;
            this.shape = shape;
            this.peak = volume;
            this.volume = shape.attack() > 0 ? 0.0F : volume;
            this.pitch = pitch;
            this.delay = delay;
            this.attenuation = attenuation;
            this.relative = relative;
            this.cx = x;
            this.cy = y;
            this.cz = z;
            this.x = x + shape.orbit();
            this.y = y;
            this.z = z;
        }

        /** Fading out with distance from the listener, to nothing at {@code reach} blocks. */
        Voice reaching(double reach) {
            this.reach = reach;
            if (shape.attack() <= 0) this.volume = peak * falloff();
            return this;
        }

        float falloff() {
            if (reach <= 0 || relative) return 1.0F;
            var camera = net.minecraft.client.Minecraft.getInstance().gameRenderer.mainCamera().position();
            double distance = Math.sqrt(camera.distanceToSqr(x, y, z));
            return (float) Math.clamp(1.0 - distance / reach, 0.0, 1.0);
        }

        public double reach() {
            return reach;
        }

        /** Meant for this player alone: see {@link ScreenHush}. */
        Voice addressed(boolean addressed) {
            this.addressed = addressed;
            return this;
        }

        public boolean addressed() {
            return addressed;
        }

        /** A plain one: vanilla's sound at vanilla's shape, with its own subtitle. */
        static Voice plain(@Nullable Component subtitle, Identifier sound, SoundSource source, float volume, float pitch, int delay,
                           Attenuation attenuation, double x, double y, double z, boolean relative) {
            return new Voice(subtitle, sound, source, volume, pitch, delay, attenuation, x, y, z, relative, Tone.PLAIN, Shape.PLAIN);
        }

        @Override
        public @Nullable Component subtitle() {
            return subtitle;
        }

        @Override
        public @Nullable Tone tone() {
            return tone == Tone.PLAIN ? null : tone;
        }

        @Override
        public boolean canStartSilent() {
            return true;
        }

        @Override
        public void tick() {
            age++;
            cx += shape.dx();
            cy += shape.dy();
            cz += shape.dz();
            double turned = shape.spin() * age;
            x = cx + shape.orbit() * Math.cos(turned);
            y = cy;
            z = cz + shape.orbit() * Math.sin(turned);
            float swell = shape.attack() > 0 ? Math.min(1.0F, age / (float) shape.attack()) : 1.0F;
            float fade = 1.0F;
            if (shape.length() > 0 && shape.release() > 0) fade = Math.clamp((shape.length() - age) / (float) shape.release(), 0.0F, 1.0F);
            volume = peak * swell * fade * falloff();
            if (shape.length() > 0 && age >= shape.length()) stop();
        }
    }
}
