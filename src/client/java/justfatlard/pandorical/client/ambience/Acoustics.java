package justfatlard.pandorical.client.ambience;

import com.mojang.blaze3d.audio.Channel;
import justfatlard.pandorical.Pandorical;
import justfatlard.pandorical.client.mixin.ChannelAccessor;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.ALC10;
import org.lwjgl.openal.EXTEfx;

/**
 * Echo and muffling: OpenAL's effects extension, which vanilla never touches, giving every sound
 * in the world the room it is heard in. One reverb, sized by the surroundings the ambience already
 * surveys, from a dry open field to a ringing cavern; and each sound muffled by the solid blocks
 * between it and the listener, by water when the listener is under it, and by the air when it
 * is far. A room lined with wool and books rings less; a dream rings long and hazy, and low.
 *
 * <p>Sounds that follow the listener (music, the interface, the ambience's own beds) are left as
 * they are. Off when Sound Physics Remastered is installed, which does all this and more.
 *
 * <p>Every OpenAL call is made on the sound engine's own thread, inside a channel's setup; the
 * room is worked out on the game thread and handed over as plain numbers.
 */
public final class Acoustics {
    private Acoustics() {}

    /** Sound Physics Remastered's id; with it installed this stands aside. */
    public static final boolean SOUND_PHYSICS = FabricLoader.getInstance().isModLoaded("sound_physics_remastered");

    /** Past this many blocks a sound is not looked through for walls; it is far enough off to be muffled by distance. */
    private static final double OCCLUSION_REACH = 48.0;
    /** Each solid block between takes this much of the treble; this much is left at most. */
    private static final float PER_BLOCK = 0.2F;
    private static final float MOST_MUFFLED = 0.12F;
    private static final float UNDERWATER = 0.25F;
    private static final float DREAM_HAZE = 0.45F;
    /** Far sounds lose their treble to the air, as they do: OpenAL's own figure, a little over its real-world one. */
    private static final float AIR = 2.0F;
    /** A dream's sounds come a little low, as if slowed. */
    private static final float DREAM_PITCH = 0.92F;

    /** The room, set on the game thread, read on the sound thread. */
    private static volatile float decay = 0.5F;
    private static volatile float send = 0.0F;
    private static volatile boolean submerged = false;
    private static volatile boolean dreaming = false;
    /** How much of the echo's treble the room soaks up: wool and books, or a dream's haze. */
    private static volatile float damping = 0.0F;
    /** How much falling snow softens the world, 0 to 1: everything a little duller while it falls. */
    private static volatile float snowfall = 0.0F;
    /** How deep underground the listener is, 0 to 1: everything heavier and duller far down. */
    private static volatile float depth = 0.0F;
    /** The share of bass every sound keeps: less high on the peaks, where the air is thin. */
    private static volatile float thin = 1.0F;
    private static final float SNOW_SOFTENS = 0.3F;
    private static final float DEPTH_DULLS = 0.25F;
    private static final float HEIGHT_THINS = 0.35F;

    /** Bumped each time the room changes, so the sound thread knows to update the effect. */
    private static volatile int roomVersion = 0;

    // Sound thread only.
    private static long context;
    private static boolean supported;
    private static int slot, effect, filter;
    private static int appliedVersion = -1;

    public static boolean active() {
        return !SOUND_PHYSICS && Ambience.on() && Ambience.acoustics();
    }

    /** Sizes the room from what the ambience surveyed. Called whenever the survey runs, and when it stops. */
    static void hear(Surroundings s) {
        float enclosed = Math.clamp(1.0F - s.get("open"), 0.0F, 1.0F);
        float cavern = s.get("cavern");
        float indoors = s.get("indoors");
        // Wool, carpet and books soak a room's echo up; bare stone keeps it ringing.
        float soft = s.get("soft");
        float newDecay = (0.4F + cavern * 3.6F + indoors * 0.5F + s.get("underground") * 0.6F) * (1.0F - soft * 0.6F);
        float newSend = active() ? enclosed * (0.12F + cavern * 0.55F + indoors * 0.08F) * (1.0F - soft * 0.5F) : 0.0F;
        float newDamping = soft;
        boolean newSubmerged = active() && s.is("submerged");
        // A dream rings: everything far off and long, whatever room it is.
        boolean newDreaming = active() && s.get("dreaming") > 0.5F;
        if (newDreaming) {
            newDecay = 7.0F;
            newSend = 0.8F;
            newDamping = 0.5F;
        }
        boolean on = active();
        snowfall = on ? Math.clamp(s.get("snow") * (1.0F - s.get("underground")), 0.0F, 1.0F) : 0.0F;
        depth = on ? Math.clamp(s.get("underground") * -s.get("altitude") / 60.0F, 0.0F, 1.0F) : 0.0F;
        thin = on ? 1.0F - HEIGHT_THINS * Math.clamp((s.get("altitude") - 80.0F) / 100.0F, 0.0F, 1.0F) : 1.0F;
        if (Math.abs(newDecay - decay) > 0.05F || Math.abs(newSend - send) > 0.01F || newSubmerged != submerged
            || newDreaming != dreaming || Math.abs(newDamping - damping) > 0.05F) {
            decay = newDecay;
            send = newSend;
            damping = newDamping;
            submerged = newSubmerged;
            dreaming = newDreaming;
            roomVersion++;
        }
    }

    /** What a sound's pitch is multiplied by: lowered in a dream, as every time the engine sets it, a ticking sound's too. */
    public static float pitchShare(SoundInstance instance) {
        return dreaming && heard(instance) ? DREAM_PITCH : 1.0F;
    }

    /** Whether a sound is in the world with the listener: not music, the interface, or a sound at the ear. */
    private static boolean heard(SoundInstance instance) {
        return active() && !instance.isRelative() && instance.getSource() != SoundSource.MUSIC && instance.getSource() != SoundSource.UI;
    }

    /**
     * What a sound about to play should get, worked out on the game thread: the share of its treble
     * left after walls and water, or a negative number to leave it alone.
     */
    public static float clarity(SoundInstance instance) {
        if (!heard(instance)) return -1.0F;
        Minecraft client = Minecraft.getInstance();
        ClientLevel level = client.level;
        if (level == null) return -1.0F;
        Vec3 ear = client.gameRenderer.mainCamera().position();
        Vec3 from = new Vec3(instance.getX(), instance.getY(), instance.getZ());
        float clarity = 1.0F;
        double distance = ear.distanceTo(from);
        if (distance <= OCCLUSION_REACH) clarity -= PER_BLOCK * wallsBetween(level, ear, from, distance);
        clarity *= (1.0F - SNOW_SOFTENS * snowfall) * (1.0F - DEPTH_DULLS * depth);
        if (submerged) clarity = Math.min(clarity, UNDERWATER);
        if (dreaming) clarity = Math.min(clarity, DREAM_HAZE);
        return Math.max(clarity, MOST_MUFFLED);
    }

    /** Solid blocks a straight line from the ear to the sound passes through, not counting the one the sound is in. */
    private static int wallsBetween(ClientLevel level, Vec3 ear, Vec3 from, double distance) {
        int walls = 0;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        BlockPos source = BlockPos.containing(from);
        long last = Long.MIN_VALUE;
        int steps = (int) Math.ceil(distance * 2);
        for (int i = 1; i < steps; i++) {
            Vec3 point = ear.lerp(from, i / (double) steps);
            at.set(point.x, point.y, point.z);
            long key = at.asLong();
            if (key == last || at.equals(source)) continue;
            last = key;
            if (level.getBlockState(at).isSolidRender() && ++walls >= 5) break;
        }
        return walls;
    }

    /**
     * On the sound thread, as a sound's channel is set up: its share of the room, its muffling, and
     * the ambience's own shaping of it, its treble and bass and where it starts.
     */
    public static void apply(Channel channel, float clarity, AmbienceSound.@org.jspecify.annotations.Nullable Tone tone) {
        int source = ((ChannelAccessor) channel).pandorical$source();
        if (tone != null && tone.start() > 0.0F) startAt.put(source, tone.start());
        boolean shaped = tone != null && tone.filtered();
        // Never set up and not wanted: vanilla's sound, untouched, without making anything.
        if (clarity < 0.0F && !shaped && context == 0) return;
        if (!ready()) return;
        // The room moves for every sound still ringing in it, so it is updated on any sound's setup.
        if (appliedVersion != roomVersion) {
            appliedVersion = roomVersion;
            EXTEfx.alEffectf(effect, EXTEfx.AL_REVERB_DECAY_TIME, Math.clamp(decay, 0.1F, 20.0F));
            EXTEfx.alEffectf(effect, EXTEfx.AL_REVERB_GAINHF, submerged ? 0.2F : 0.85F * (1.0F - damping * 0.7F));
            EXTEfx.alAuxiliaryEffectSloti(slot, EXTEfx.AL_EFFECTSLOT_EFFECT, effect);
            EXTEfx.alAuxiliaryEffectSlotf(slot, EXTEfx.AL_EFFECTSLOT_GAIN, Math.clamp(send, 0.0F, 1.0F));
        }
        if (clarity < 0.0F && !shaped) {
            AL10.alSourcef(source, EXTEfx.AL_AIR_ABSORPTION_FACTOR, 0.0F);
            AL10.alSourcei(source, EXTEfx.AL_DIRECT_FILTER, EXTEfx.AL_FILTER_NULL);
            org.lwjgl.openal.AL11.alSource3i(source, EXTEfx.AL_AUXILIARY_SEND_FILTER, EXTEfx.AL_EFFECTSLOT_NULL, 0, EXTEfx.AL_FILTER_NULL);
            return;
        }
        float treble = (clarity < 0.0F ? 1.0F : clarity) * (tone != null ? tone.treble() : 1.0F);
        float bass = (tone != null ? tone.bass() : 1.0F) * (clarity < 0.0F ? 1.0F : thin);
        // One filter, set again for each source: OpenAL copies it onto the source as it is attached.
        if (bass < 1.0F) {
            EXTEfx.alFilteri(filter, EXTEfx.AL_FILTER_TYPE, EXTEfx.AL_FILTER_BANDPASS);
            EXTEfx.alFilterf(filter, EXTEfx.AL_BANDPASS_GAIN, 1.0F);
            EXTEfx.alFilterf(filter, EXTEfx.AL_BANDPASS_GAINLF, Math.clamp(bass, 0.0F, 1.0F));
            EXTEfx.alFilterf(filter, EXTEfx.AL_BANDPASS_GAINHF, Math.clamp(treble, 0.0F, 1.0F));
        } else {
            EXTEfx.alFilteri(filter, EXTEfx.AL_FILTER_TYPE, EXTEfx.AL_FILTER_LOWPASS);
            EXTEfx.alFilterf(filter, EXTEfx.AL_LOWPASS_GAIN, 1.0F);
            EXTEfx.alFilterf(filter, EXTEfx.AL_LOWPASS_GAINHF, Math.clamp(treble, 0.0F, 1.0F));
        }
        AL10.alSourcei(source, EXTEfx.AL_DIRECT_FILTER, filter);
        if (clarity < 0.0F) {
            // Shaped, but with no room to ring in.
            org.lwjgl.openal.AL11.alSource3i(source, EXTEfx.AL_AUXILIARY_SEND_FILTER, EXTEfx.AL_EFFECTSLOT_NULL, 0, EXTEfx.AL_FILTER_NULL);
            return;
        }
        AL10.alSourcef(source, EXTEfx.AL_AIR_ABSORPTION_FACTOR, AIR);
        org.lwjgl.openal.AL11.alSource3i(source, EXTEfx.AL_AUXILIARY_SEND_FILTER, slot, 0, EXTEfx.AL_FILTER_NULL);
    }

    /** Where each source about to start should start, in seconds: set up before its buffer arrives, used as it plays. */
    private static final java.util.Map<Integer, Float> startAt = new java.util.concurrent.ConcurrentHashMap<>();

    /** On the sound thread, as a channel starts: moved partway in when its sound was shaped to start there. */
    public static void starting(Channel channel) {
        Float seconds = startAt.remove(((ChannelAccessor) channel).pandorical$source());
        if (seconds != null) AL10.alSourcef(((ChannelAccessor) channel).pandorical$source(), org.lwjgl.openal.AL11.AL_SEC_OFFSET, seconds);
    }

    /** Makes the effect, its slot and the filter for the sound engine's current context, once per context. */
    private static boolean ready() {
        long current = ALC10.alcGetCurrentContext();
        if (current == 0) return false;
        if (current == context) return supported;
        context = current;
        appliedVersion = -1;
        long device = ALC10.alcGetContextsDevice(current);
        supported = ALC10.alcIsExtensionPresent(device, "ALC_EXT_EFX");
        if (!supported) {
            Pandorical.LOGGER.info("[pandorical] this sound device has no effects extension; no echo or muffling");
            return false;
        }
        slot = EXTEfx.alGenAuxiliaryEffectSlots();
        effect = EXTEfx.alGenEffects();
        EXTEfx.alEffecti(effect, EXTEfx.AL_EFFECT_TYPE, EXTEfx.AL_EFFECT_REVERB);
        EXTEfx.alEffectf(effect, EXTEfx.AL_REVERB_DENSITY, 0.8F);
        EXTEfx.alEffectf(effect, EXTEfx.AL_REVERB_DIFFUSION, 0.9F);
        EXTEfx.alEffectf(effect, EXTEfx.AL_REVERB_GAIN, 0.6F);
        EXTEfx.alEffectf(effect, EXTEfx.AL_REVERB_REFLECTIONS_GAIN, 0.4F);
        EXTEfx.alEffectf(effect, EXTEfx.AL_REVERB_LATE_REVERB_GAIN, 1.0F);
        filter = EXTEfx.alGenFilters();
        EXTEfx.alFilteri(filter, EXTEfx.AL_FILTER_TYPE, EXTEfx.AL_FILTER_LOWPASS);
        if (AL10.alGetError() != AL10.AL_NO_ERROR) {
            Pandorical.LOGGER.warn("[pandorical] the sound device refused the echo effect; no echo or muffling");
            supported = false;
        }
        return supported;
    }
}
