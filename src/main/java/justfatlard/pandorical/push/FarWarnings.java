package justfatlard.pandorical.push;

import justfatlard.pandorical.protocol.FarSoundS2C;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * Far warnings of real danger, through the far-sound path: a warden's heartbeat felt faintly
 * through the stone from up to 96 blocks, a living wither's moan from up to 160, and in the End
 * the dragon's growl across the island. Each only while the creature is really there and loaded,
 * and never once the player is near enough to hear it as the game does. Each player is looked
 * around for every two seconds, staggered, so a full server spreads the looking.
 */
public final class FarWarnings {
    private FarWarnings() {}

    private static final int EVERY = 40;
    private static final double WARDEN_REACH = 96.0, WARDEN_HEARD = 16.0;
    private static final double WITHER_REACH = 160.0, WITHER_HEARD = 24.0;
    /** The dragon's own growl carries about this far; past it, Pandorical's takes over. */
    private static final double DRAGON_HEARD = 80.0;
    private static final Identifier HEARTBEAT = Identifier.withDefaultNamespace("entity.warden.heartbeat");
    private static final Identifier WITHER = Identifier.withDefaultNamespace("entity.wither.ambient");
    private static final Identifier GROWL = Identifier.withDefaultNamespace("entity.ender_dragon.growl");
    private static final RandomSource random = RandomSource.create();

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(FarWarnings::tick);
    }

    private static void tick(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if ((server.getTickCount() + player.getId()) % EVERY != 0) continue;
            if (player.isSpectator() || !ServerPlayNetworking.canSend(player, FarSoundS2C.TYPE)) continue;
            listen(player);
        }
    }

    private static void listen(ServerPlayer player) {
        ServerLevel level = player.level();
        // A heartbeat each look, two seconds apart, as long as the warden is there.
        Entity warden = nearest(level, player, EntityTypes.WARDEN, WARDEN_REACH);
        if (warden != null) {
            double distance = warden.distanceTo(player);
            if (distance > WARDEN_HEARD) send(player, warden, HEARTBEAT, 0.2F + 0.25F * (float) (1.0 - distance / WARDEN_REACH));
        }
        // A wither now and then, one look in three.
        Entity wither = nearest(level, player, EntityTypes.WITHER, WITHER_REACH);
        if (wither != null && wither.distanceTo(player) > WITHER_HEARD && random.nextInt(3) == 0) send(player, wither, WITHER, 0.6F);
        // The dragon, anywhere in the End, one look in four.
        if (level.dimension() == Level.END && random.nextInt(4) == 0) {
            Entity dragon = null;
            for (Entity each : level.getDragons()) {
                if (each.isAlive() && (dragon == null || each.distanceToSqr(player) < dragon.distanceToSqr(player))) dragon = each;
            }
            if (dragon != null && dragon.distanceTo(player) > DRAGON_HEARD) send(player, dragon, GROWL, 0.8F);
        }
    }

    /** The nearest living one of these among the entities already loaded: the look never loads a chunk. */
    private static @Nullable Entity nearest(ServerLevel level, ServerPlayer player, EntityType<?> type, double reach) {
        Entity best = null;
        for (Entity each : level.getEntities(type, new AABB(player.blockPosition()).inflate(reach), Entity::isAlive)) {
            if (each.distanceToSqr(player) > reach * reach) continue;
            if (best == null || each.distanceToSqr(player) < best.distanceToSqr(player)) best = each;
        }
        return best;
    }

    private static void send(ServerPlayer player, Entity from, Identifier sound, float loudness) {
        ServerPlayNetworking.send(player, new FarSoundS2C(sound, from.getX(), from.getEyeY(), from.getZ(), loudness));
    }
}
