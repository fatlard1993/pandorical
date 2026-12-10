package justfatlard.pandorical.client.ambience;

import justfatlard.pandorical.protocol.FarSoundS2C;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/**
 * A real sound the server says happened too far off to send, played from its direction: as late
 * as vanilla's own far thunder would come, dull and low with distance.
 */
final class FarSounds {
    private FarSounds() {}

    /** Blocks a second, as the game's own distance delay for far sounds has it. */
    private static final double SPEED = 40.0;
    private static final int LATEST = 160;
    /** Placed this far toward it: far enough to be heard from that side, near enough to be heard at all. */
    private static final double STANDS_AT = 24.0;
    private static final double FADES_OVER = 256.0;

    /** How many of each far sound were played, for the tests. */
    private static final java.util.Map<net.minecraft.resources.Identifier, Integer> counted = new java.util.concurrent.ConcurrentHashMap<>();

    static int heard(net.minecraft.resources.Identifier sound) {
        return counted.getOrDefault(sound, 0);
    }

    static void heard(FarSoundS2C far) {
        Minecraft client = Minecraft.getInstance();
        if (!Ambience.on() || client.player == null) return;
        counted.merge(far.sound(), 1, Integer::sum);
        Vec3 ear = client.gameRenderer.mainCamera().position();
        Vec3 toward = new Vec3(far.x(), far.y(), far.z()).subtract(ear);
        double distance = toward.length();
        if (distance < 1.0) return;
        float faded = (float) Math.clamp(1.0 - (distance - 64.0) / FADES_OVER, 0.1, 1.0);
        Vec3 at = ear.add(toward.scale(STANDS_AT / distance));
        int late = (int) Math.min(LATEST, Math.round(distance / SPEED * 20));
        client.getSoundManager().playDelayed(new AmbienceSound.Voice(null, far.sound(), SoundSource.AMBIENT,
            Math.clamp(far.loudness(), 0.0F, 1.0F) * 0.7F * faded * (float) Ambience.volume(), 0.85F, 0,
            SoundInstance.Attenuation.NONE, at.x, at.y, at.z, false,
            new AmbienceSound.Tone(0.12F + 0.25F * faded, 1.0F, 0.0F), AmbienceSound.Shape.PLAIN), late);
    }
}
