package justfatlard.pandorical.api;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Bodies: a death drawn as a limp fall instead of the game's sideways topple, and a figure drawn in
 * place of the block it stands for. Only drawing. The client works the fall out itself from one
 * message, so nothing about a body is simulated, saved or ticked on the server, and a client that
 * cannot draw it sees the game's own death.
 */
public interface BodyApi {

    /**
     * What a fall comes to.
     *
     * @param leaves a block the death put down, not drawn until the fall is over, or null
     * @param figure the entity id of a figure the fall ends as, in the sleeping pose or dead, shown once it
     *               has, or 0 for a fall that ends by fading
     * @param feet   where the figure's feet are; null without a figure
     * @param yaw    the figure's yaw
     */
    record Landing(@Nullable BlockPos leaves, int figure, @Nullable Vec3 feet, float yaw) {
        public static final Landing FADES = new Landing(null, 0, null, 0F);

        /** Fades, and uncovers a block. */
        public static Landing on(BlockPos leaves) {
            return new Landing(leaves, 0, null, 0F);
        }
    }

    /**
     * Everybody who can see this dying entity, itself included, sees it fall. Call as it dies, before
     * it is gone from the world.
     */
    void fall(LivingEntity dying, Vec3 push, Landing landing);

    /** How a death by this sends a body off: the way it was already going, and away from what hit it. */
    Vec3 push(LivingEntity dying, DamageSource source);

    /**
     * For this viewer, the block entity here is not drawn for as long as the entity of this id is in
     * their world. The block is otherwise as it was: aimed at, clicked and broken.
     */
    void drawnInstead(ServerPlayer viewer, int entityId, BlockPos block);
}
