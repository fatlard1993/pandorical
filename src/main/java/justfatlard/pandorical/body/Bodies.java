package justfatlard.pandorical.body;

import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;

import justfatlard.pandorical.api.BodyApi;
import justfatlard.pandorical.protocol.DrawnInsteadS2C;
import justfatlard.pandorical.protocol.RagdollS2C;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** The server's half of {@link BodyApi}: one message a death, and nothing kept. */
public final class Bodies implements BodyApi {
    public static final Bodies INSTANCE = new Bodies();

    /** Blocks a tick. Thrown much further than this and a body lands out of sight of what it left. */
    private static final double FASTEST = 0.45;

    private Bodies() {}

    /** Once on each side, before any player connects: it registers the payload types. */
    public static void register() {
        PayloadTypeRegistry.clientboundPlay().register(RagdollS2C.TYPE, RagdollS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(DrawnInsteadS2C.TYPE, DrawnInsteadS2C.STREAM_CODEC);
    }

    @Override
    public void fall(LivingEntity dying, Vec3 push, Landing landing) {
        if (!(dying.level() instanceof ServerLevel)) return;
        Optional<RagdollS2C.Rest> rest = landing.figure() == 0 || landing.feet() == null ? Optional.empty()
            : Optional.of(new RagdollS2C.Rest(landing.figure(), landing.feet(), landing.yaw()));
        RagdollS2C packet = new RagdollS2C(dying.getId(), push, Optional.ofNullable(landing.leaves()), rest);
        Set<ServerPlayer> viewers = new LinkedHashSet<>(PlayerLookup.tracking(dying));
        if (dying instanceof ServerPlayer self) viewers.add(self);
        for (ServerPlayer viewer : viewers) {
            if (ServerPlayNetworking.canSend(viewer, RagdollS2C.TYPE)) ServerPlayNetworking.send(viewer, packet);
        }
    }

    @Override
    public Vec3 push(LivingEntity dying, DamageSource source) {
        Vec3 going = dying instanceof ServerPlayer player ? player.getKnownMovement() : dying.getDeltaMovement();
        Vec3 push = new Vec3(going.x * 0.7, Math.max(going.y, -0.3) * 0.7, going.z * 0.7);
        Vec3 from = source.getSourcePosition();
        if (from != null) {
            Vec3 away = new Vec3(dying.getX() - from.x, 0, dying.getZ() - from.z);
            double hard = source.is(DamageTypeTags.IS_EXPLOSION) ? 0.5 : source.is(DamageTypeTags.IS_PROJECTILE) ? 0.3 : 0.22;
            if (away.lengthSqr() > 1.0E-4) push = push.add(away.normalize().scale(hard)).add(0, hard * 0.6, 0);
            else push = push.add(0, hard, 0);
        }
        return push.lengthSqr() > FASTEST * FASTEST ? push.normalize().scale(FASTEST) : push;
    }

    @Override
    public void drawnInstead(ServerPlayer viewer, int entityId, BlockPos block) {
        if (ServerPlayNetworking.canSend(viewer, DrawnInsteadS2C.TYPE)) {
            ServerPlayNetworking.send(viewer, new DrawnInsteadS2C(entityId, block.immutable()));
        }
    }
}
