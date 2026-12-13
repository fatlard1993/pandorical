package justfatlard.pandorical.push;

import justfatlard.pandorical.api.ShapedSound;
import justfatlard.pandorical.protocol.ShapedSoundS2C;
import justfatlard.pandorical.protocol.ShapedSoundToS2C;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Shaped sounds from the server: the whole shape to a Pandorical client, and to any other the
 * sound and each layer plainly, held to vanilla's pitch range, so nobody hears silence where a
 * player made music. Both in the records category, the Jukebox/Note Blocks slider's.
 *
 * <p>"Any other" includes a Pandorical older than shaped sounds, not only a vanilla game. A plain
 * layer is sent on its own tick, the server holding it back for its delay: a voice built of a pop
 * and then a chime sent all at once is a pile of noise, the same sounds a few ticks apart still
 * reads as the one sound.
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

    /**
     * To one player, on its own channel where the client has it, so the client knows the sound was
     * meant for it alone: that is what a screen hushing everything else still lets through.
     */
    public static void playTo(ServerPlayer player, Vec3 at, ShapedSound sound, double range) {
        if (player == null || at == null || sound == null) return;
        double reach = Math.clamp(range, 1.0, MAX_RANGE);
        if (ServerPlayNetworking.canSend(player, ShapedSoundToS2C.TYPE)) {
            ServerPlayNetworking.send(player, new ShapedSoundToS2C(new ShapedSoundS2C(sound, at.x, at.y, at.z, (float) reach)));
            return;
        }
        send(player, at, sound, reach);
    }

    private static void send(ServerPlayer player, Vec3 at, ShapedSound sound, double reach) {
        if (ServerPlayNetworking.canSend(player, ShapedSoundS2C.TYPE)) {
            ServerPlayNetworking.send(player, new ShapedSoundS2C(sound, at.x, at.y, at.z, (float) reach));
            return;
        }
        plainly(player, at, sound, reach);
    }

    /** A plain layer waiting out its delay, the client having no way to be asked to play one late. */
    private record Due(long tick, ServerPlayer player, Vec3 at, Identifier sound, float volume, float pitch,
                       double reach, long seed) {}

    /** Touched on the server thread only. */
    private static final List<Due> DUE = new ArrayList<>();

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(ShapedSounds::tick);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> DUE.clear());
    }

    /** The plain form, whatever the client could take: public for the gametest that checks its timing. */
    public static void plainly(ServerPlayer player, Vec3 at, ShapedSound sound, double reach) {
        long seed = player.level().getRandom().nextLong();
        plain(player, at, sound.sound(), sound.volume(), sound.pitch(), reach, seed);
        long now = player.level().getServer().getTickCount();
        for (ShapedSound.Layer layer : sound.layers()) {
            float volume = sound.volume() * layer.volume();
            float pitch = sound.pitch() * layer.pitch();
            if (layer.delay() <= 0) plain(player, at, layer.sound(), volume, pitch, reach, seed);
            else DUE.add(new Due(now + layer.delay(), player, at, layer.sound(), volume, pitch, reach, seed));
        }
    }

    private static void tick(MinecraftServer server) {
        if (DUE.isEmpty()) return;
        long now = server.getTickCount();
        DUE.removeIf(due -> {
            if (due.tick() > now) return false;
            if (!due.player().hasDisconnected()) {
                plain(due.player(), due.at(), due.sound(), due.volume(), due.pitch(), due.reach(), due.seed());
            }
            return true;
        });
    }

    private static void plain(ServerPlayer player, Vec3 at, Identifier id, float volume, float pitch, double reach, long seed) {
        if (volume <= 0.0F) return;
        var packet = new ClientboundSoundPacket(holder(id), SoundSource.RECORDS, at.x, at.y, at.z,
            ShapedSound.vanillaVolume(volume, reach), ShapedSound.vanillaPitch(pitch), seed);
        player.connection.send(packet);
        var watching = watcher;
        if (watching != null) watching.accept(player, packet);
    }

    private static volatile java.util.function.BiConsumer<ServerPlayer, ClientboundSoundPacket> watcher;

    /** For a gametest: told each plain sound as it is sent. Null stops watching. */
    public static void watch(java.util.function.BiConsumer<ServerPlayer, ClientboundSoundPacket> watching) {
        watcher = watching;
    }

    /** The game's own event where it has one, sent by its number; anything else by name. */
    private static Holder<SoundEvent> holder(Identifier id) {
        return BuiltInRegistries.SOUND_EVENT.get(id).<Holder<SoundEvent>>map(reference -> reference)
            .orElseGet(() -> Holder.direct(SoundEvent.createVariableRangeEvent(id)));
    }
}
