package justfatlard.pandorical.api;

import net.minecraft.resources.Identifier;

import java.util.List;

/**
 * One sound shaped the way a composed sound or an ambience strand is, for
 * {@link PandoricalApi#playShaped} to play from the server: any of the game's sounds, at a pitch
 * from 0.1 to 6 rather than vanilla's half to double, with its treble or bass taken away, started
 * partway in and cut short, swelled in and faded out, moving while it plays, and stacked with other
 * sounds into one voice.
 *
 * <p>A Pandorical client plays all of it; any other client is sent the sound and each layer plainly,
 * at vanilla's pitch range, so everybody hears something.
 *
 * <pre>{@code
 * ShapedSound chirp = ShapedSound.of(Identifier.withDefaultNamespace("block.amethyst_block.chime"))
 *     .pitch(3.0F).start(0.05F).length(0.15F).treble(0.6F);
 * PandoricalApi.playShaped(level, Vec3.atCenterOf(pos), chirp, 48);
 * }</pre>
 *
 * @param sound   the sound event's id; one the game has no file for plays nothing
 * @param volume  0 to 1
 * @param pitch   0.1 to 6, where 1 is the sound as recorded
 * @param treble  the share of its treble kept, 0 to 1
 * @param bass    the share of its bass kept, 0 to 1
 * @param start   seconds into the sound it starts at
 * @param length  seconds it lasts before it stops, 0 for the whole sound
 * @param attack  seconds it swells in over
 * @param release seconds it fades out over at the end of its {@code length}; nothing without one
 * @param mx      how it moves, in blocks a second, east
 * @param my      up
 * @param mz      south
 * @param orbit   the radius, in blocks, of a circle it goes round its spot in; 0 for none
 * @param spin    turns a second round that circle, negative the other way
 * @param layers  further sounds played with it as one voice, each sharing its shaping
 */
public record ShapedSound(Identifier sound, float volume, float pitch, float treble, float bass,
                          float start, float length, float attack, float release,
                          float mx, float my, float mz, float orbit, float spin, List<Layer> layers) {

    /** As many layers as one voice carries; more are left off. */
    public static final int MAX_LAYERS = 8;
    public static final float MIN_PITCH = 0.1F;
    public static final float MAX_PITCH = 6.0F;
    /** What vanilla's sound engine holds a pitch to, and so what a client without Pandorical hears. */
    public static final float VANILLA_MIN_PITCH = 0.5F;
    public static final float VANILLA_MAX_PITCH = 2.0F;
    /** How far a vanilla sound carries at full volume, in blocks. */
    public static final float VANILLA_REACH = 16.0F;

    /**
     * Another sound in the voice, played with the first.
     *
     * @param volume a share of the voice's volume
     * @param pitch  a share of the voice's pitch: 2 is an octave up
     * @param delay  ticks after the voice it comes in
     */
    public record Layer(Identifier sound, float volume, float pitch, int delay) {
        public Layer {
            volume = Math.clamp(volume, 0.0F, 1.0F);
            pitch = Math.clamp(pitch, MIN_PITCH, MAX_PITCH);
            delay = Math.clamp(delay, 0, 200);
        }
    }

    public ShapedSound {
        volume = Math.clamp(volume, 0.0F, 1.0F);
        pitch = Math.clamp(pitch, MIN_PITCH, MAX_PITCH);
        treble = Math.clamp(treble, 0.0F, 1.0F);
        bass = Math.clamp(bass, 0.0F, 1.0F);
        start = Math.max(0.0F, start);
        length = Math.max(0.0F, length);
        attack = Math.max(0.0F, attack);
        release = Math.max(0.0F, release);
        orbit = Math.max(0.0F, orbit);
        layers = List.copyOf(layers.size() > MAX_LAYERS ? layers.subList(0, MAX_LAYERS) : layers);
    }

    /** The sound as recorded: full volume, its own pitch, unshaped. */
    public static ShapedSound of(Identifier sound) {
        return new ShapedSound(sound, 1.0F, 1.0F, 1.0F, 1.0F, 0, 0, 0, 0, 0, 0, 0, 0, 0, List.of());
    }

    public ShapedSound volume(float volume) {
        return new ShapedSound(sound, volume, pitch, treble, bass, start, length, attack, release, mx, my, mz, orbit, spin, layers);
    }

    public ShapedSound pitch(float pitch) {
        return new ShapedSound(sound, volume, pitch, treble, bass, start, length, attack, release, mx, my, mz, orbit, spin, layers);
    }

    public ShapedSound treble(float treble) {
        return new ShapedSound(sound, volume, pitch, treble, bass, start, length, attack, release, mx, my, mz, orbit, spin, layers);
    }

    public ShapedSound bass(float bass) {
        return new ShapedSound(sound, volume, pitch, treble, bass, start, length, attack, release, mx, my, mz, orbit, spin, layers);
    }

    public ShapedSound start(float start) {
        return new ShapedSound(sound, volume, pitch, treble, bass, start, length, attack, release, mx, my, mz, orbit, spin, layers);
    }

    public ShapedSound length(float length) {
        return new ShapedSound(sound, volume, pitch, treble, bass, start, length, attack, release, mx, my, mz, orbit, spin, layers);
    }

    public ShapedSound attack(float attack) {
        return new ShapedSound(sound, volume, pitch, treble, bass, start, length, attack, release, mx, my, mz, orbit, spin, layers);
    }

    public ShapedSound release(float release) {
        return new ShapedSound(sound, volume, pitch, treble, bass, start, length, attack, release, mx, my, mz, orbit, spin, layers);
    }

    /** Moving at this many blocks a second. */
    public ShapedSound motion(float mx, float my, float mz) {
        return new ShapedSound(sound, volume, pitch, treble, bass, start, length, attack, release, mx, my, mz, orbit, spin, layers);
    }

    /** Going round its spot in a circle this many blocks across the middle, this many turns a second. */
    public ShapedSound orbit(float radius, float turnsPerSecond) {
        return new ShapedSound(sound, volume, pitch, treble, bass, start, length, attack, release, mx, my, mz, radius, turnsPerSecond, layers);
    }

    public ShapedSound layers(List<Layer> layers) {
        return new ShapedSound(sound, volume, pitch, treble, bass, start, length, attack, release, mx, my, mz, orbit, spin, layers);
    }

    /** What a client without Pandorical is sent for the pitch: vanilla's own range. */
    public static float vanillaPitch(float pitch) {
        return Math.clamp(pitch, VANILLA_MIN_PITCH, VANILLA_MAX_PITCH);
    }

    /**
     * What a client without Pandorical is sent for the volume, to be heard as far as {@code range}:
     * vanilla carries a sound sixteen blocks for each whole of volume past one, and plays it no
     * louder than one, so a range past sixteen is volume past one, as a jukebox's own song is sent.
     */
    public static float vanillaVolume(float volume, double range) {
        return range <= VANILLA_REACH ? volume : (float) (volume * range / VANILLA_REACH);
    }
}
