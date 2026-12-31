package justfatlard.pandorical.entitymodel;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import justfatlard.pandorical.api.DisguiseApi;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.protocol.EntityDisguiseS2C;
import justfatlard.pandorical.protocol.InhabitS2C;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.networking.v1.EntityTrackingEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * Which entities are drawn as which mob, told to whoever is tracking them: kept, sent and dropped
 * exactly as {@link EntityModelRegistry} keeps entity models.
 */
public final class EntityDisguises implements DisguiseApi {
    public static final EntityDisguises INSTANCE = new EntityDisguises();

    private record Assigned(Entity entity, EntityType<?> as, EntityDisguiseS2C packet) {}

    private final Map<UUID, Assigned> assigned = new ConcurrentHashMap<>();

    private EntityDisguises() {}

    /** Once on each side, before any player connects: it registers the payload type. */
    public static void register() {
        PayloadTypeRegistry.clientboundPlay().register(EntityDisguiseS2C.TYPE, EntityDisguiseS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(InhabitS2C.TYPE, InhabitS2C.STREAM_CODEC);
        EntityTrackingEvents.START_TRACKING.register((entity, player) -> INSTANCE.sendTo(entity, player));
        ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) ->
            INSTANCE.assigned.computeIfPresent(entity.getUUID(), (uuid, a) -> a.entity() == entity ? null : a));
        PandoricalApi.onPlayerReady(player -> {
            for (Assigned a : INSTANCE.assigned.values()) {
                if (PlayerLookup.tracking(a.entity()).contains(player)) INSTANCE.sendTo(a.entity(), player);
            }
        });
    }

    @Override
    public void set(LivingEntity entity, EntityType<?> as) {
        if (entity == null || as == null) return;
        EntityDisguiseS2C packet = new EntityDisguiseS2C(entity.getId(), BuiltInRegistries.ENTITY_TYPE.getKey(as).toString());
        Assigned was = assigned.put(entity.getUUID(), new Assigned(entity, as, packet));
        if (was != null && was.entity() == entity && Objects.equals(was.packet(), packet)) return;
        broadcast(entity, packet);
    }

    @Override
    public void clear(LivingEntity entity) {
        if (entity == null || assigned.remove(entity.getUUID()) == null) return;
        broadcast(entity, EntityDisguiseS2C.clear(entity.getId()));
    }

    @Override
    public @Nullable EntityType<?> get(LivingEntity entity) {
        Assigned a = entity == null ? null : assigned.get(entity.getUUID());
        return a == null || a.entity() != entity ? null : a.as();
    }

    @Override
    public void inhabit(ServerPlayer player, @Nullable Entity body) {
        if (canInhabit(player)) ServerPlayNetworking.send(player, body == null ? InhabitS2C.NOBODY : new InhabitS2C(body.getId()));
    }

    @Override
    public boolean canInhabit(ServerPlayer player) {
        return ServerPlayNetworking.canSend(player, InhabitS2C.TYPE);
    }

    /** @hidden Every disguise, as the server stops: entities are not unloaded as a level closes. */
    public void forgetAll() {
        assigned.clear();
    }

    private void sendTo(Entity entity, ServerPlayer player) {
        Assigned a = assigned.get(entity.getUUID());
        if (a != null && a.entity() == entity) send(player, a.packet());
    }

    private static void broadcast(Entity entity, EntityDisguiseS2C packet) {
        if (!(entity.level() instanceof ServerLevel)) return;
        for (ServerPlayer player : PlayerLookup.tracking(entity)) send(player, packet);
    }

    private static void send(ServerPlayer player, EntityDisguiseS2C packet) {
        if (ServerPlayNetworking.canSend(player, EntityDisguiseS2C.TYPE)) ServerPlayNetworking.send(player, packet);
    }
}
