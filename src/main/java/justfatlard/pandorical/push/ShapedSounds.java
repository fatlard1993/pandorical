package justfatlard.pandorical.push;

import justfatlard.pandorical.api.ShapedSound;
import justfatlard.pandorical.protocol.ShapedSoundS2C;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/**
 * Shaped sounds from the server: the whole shape to a Pandorical client, and to any other the
 * sound and each layer plainly, held to vanilla's pitch range, so nobody hears silence where a
 * player made music. Both in the records category, the Jukebox/Note Blocks slider's.
 */
public final class ShapedSounds {
    private ShapedSounds() {}

    /** As far as anybody is sent one, in blocks: a shaped sound is not a broadcast to the dimension. */
    public static final double MAX_RANGE = 256.0;

    public static void play(ServerLevel level, Vec3 at, ShapedSound sound, double range) {
        if (level == null || at == null || sound == null) return;
        double reach = Math.clamp(range, 1.0, MAX_RANGE);
        for (ServerPlayer player : level.players()) {
            if (player.position().distanceToSqr(at) > reach * reach) continue;
            send(player, at, sound, reach);
        }
    }

    public static void playTo(ServerPlayer player, Vec3 at, ShapedSound sound, double range) {
        if (player == null || at == null || sound == null) return;
        send(player, at, sound, Math.clamp(range, 1.0, MAX_RANGE));
    }

    private static void send(ServerPlayer player, Vec3 at, ShapedSound sound, double reach) {
        if (ServerPlayNetworking.canSend(player, ShapedSoundS2C.TYPE)) {
            ServerPlayNetworking.send(player, new ShapedSoundS2C(sound, at.x, at.y, at.z, (float) reach));
            return;
        }
        // Each layer at once: a vanilla client cannot be asked to play one late.
        long seed = player.level().getRandom().nextLong();
        plain(player, at, sound.sound(), sound.volume(), sound.pitch(), reach, seed);
        for (ShapedSound.Layer layer : sound.layers()) {
            plain(player, at, layer.sound(), sound.volume() * layer.volume(), sound.pitch() * layer.pitch(), reach, seed);
        }
    }

    private static void plain(ServerPlayer player, Vec3 at, Identifier id, float volume, float pitch, double reach, long seed) {
        if (volume <= 0.0F) return;
        player.connection.send(new ClientboundSoundPacket(holder(id), SoundSource.RECORDS, at.x, at.y, at.z,
            ShapedSound.vanillaVolume(volume, reach), ShapedSound.vanillaPitch(pitch), seed));
    }

    /** The game's own event where it has one, sent by its number; anything else by name. */
    private static Holder<SoundEvent> holder(Identifier id) {
        return BuiltInRegistries.SOUND_EVENT.get(id).<Holder<SoundEvent>>map(reference -> reference)
            .orElseGet(() -> Holder.direct(SoundEvent.createVariableRangeEvent(id)));
    }
}
