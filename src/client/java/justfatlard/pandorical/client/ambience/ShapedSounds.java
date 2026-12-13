package justfatlard.pandorical.client.ambience;

import justfatlard.pandorical.api.ShapedSound;
import justfatlard.pandorical.protocol.ShapedSoundS2C;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundSource;

import java.util.ArrayList;
import java.util.List;

/**
 * Sounds the server shaped, played as the ambience's own voices are: past vanilla's pitch range,
 * filtered, cut, swelled and faded, moving, layered. Music a player made, so it plays whether or
 * not the richer ambience is on, in the records category, and fades with distance to nothing at
 * the reach the server gave.
 */
public final class ShapedSounds {
    private ShapedSounds() {}

    /** Voices one tick may start: a chord on every track at once is a lot of channels, but not all of them. */
    private static final int VOICES_A_TICK = 48;
    private static int startedThisTick;
    private static long tickStarted = Long.MIN_VALUE;

    /** For the tests: how many voices were started, and the last few. */
    private static int played;
    private static final List<AmbienceSound.Voice> recent = new ArrayList<>();
    private static final int KEEP = 16;

    public static void heard(ShapedSoundS2C payload) {
        heard(payload, false);
    }

    /** @param addressed played to this player alone, and so heard through a hushing screen */
    public static void heard(ShapedSoundS2C payload, boolean addressed) {
        Minecraft client = Minecraft.getInstance();
        if (client.level == null) return;
        long now = client.level.getGameTime();
        if (now != tickStarted) {
            tickStarted = now;
            startedThisTick = 0;
        }
        ShapedSound s = payload.sound();
        voice(client, s, s.sound(), s.volume(), s.pitch(), 0, payload, addressed);
        for (ShapedSound.Layer layer : s.layers()) {
            voice(client, s, layer.sound(), s.volume() * layer.volume(), s.pitch() * layer.pitch(), layer.delay(), payload, addressed);
        }
    }

    private static void voice(Minecraft client, ShapedSound s, Identifier sound, float volume, float pitch, int delay, ShapedSoundS2C at,
                              boolean addressed) {
        if (volume <= 0.0F || startedThisTick >= VOICES_A_TICK) return;
        startedThisTick++;
        AmbienceSound.Tone tone = s.treble() < 1.0F || s.bass() < 1.0F || s.start() > 0.0F
            ? new AmbienceSound.Tone(s.treble(), s.bass(), s.start()) : AmbienceSound.Tone.PLAIN;
        int length = Math.round(s.length() * 20), attack = Math.round(s.attack() * 20), release = Math.round(s.release() * 20);
        double spin = s.spin() * Math.PI * 2 / 20;
        AmbienceSound.Shape shape = new AmbienceSound.Shape(length, attack, release, s.mx() / 20.0, s.my() / 20.0, s.mz() / 20.0,
            s.orbit(), spin);
        var instance = new AmbienceSound.Voice(null, sound, SoundSource.RECORDS, volume, pitch, 0,
            SoundInstance.Attenuation.NONE, at.x(), at.y(), at.z(), false, tone, shape).reaching(at.reach()).addressed(addressed);
        if (delay > 0) client.getSoundManager().playDelayed(instance, delay);
        else client.getSoundManager().play(instance);
        played++;
        recent.add(instance);
        if (recent.size() > KEEP) recent.remove(0);
    }

    /** How many shaped voices this client has started; for tests. */
    public static int played() {
        return played;
    }

    /** The last voice started, or null; for tests. */
    public static SoundInstance last() {
        return recent.isEmpty() ? null : recent.get(recent.size() - 1);
    }

    /** The last few voices started, oldest first; for tests. */
    public static List<SoundInstance> recent() {
        return List.copyOf(recent);
    }
}
