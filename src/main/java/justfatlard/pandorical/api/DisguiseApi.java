package justfatlard.pandorical.api;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * Draw a living entity as another kind of mob: an NPC drawn as a pillager, a villager or a skeleton,
 * walking, looking and swinging as it does, with what it holds and wears in that mob's hands and on
 * its head, and its name over it.
 *
 * <p>Only the drawing changes. The entity keeps its own hitbox, sounds and behaviour; a client without
 * this feature draws it as itself. The mob drawn is the game's own, at its own size: a disguise is a
 * whole other body, where {@link EntityModelApi} reshapes the entity's own.
 *
 * <p>Broadcast off real entity tracking, as {@link EntityModelApi} is: one {@link #set} reaches every
 * player tracking the entity now or later. Sent only to clients that registered
 * {@code pandorical:entity_disguise} (new in 15.46). Kept by UUID and dropped when the entity unloads:
 * set it again when the entity loads. Set over an entity model, the disguise is drawn.
 */
public interface DisguiseApi {

    /** Set or replace the mob it is drawn as: a living kind, or it is drawn as itself. */
    void set(LivingEntity entity, EntityType<?> as);

    /** Drawn as itself again. No-op if none is set. */
    void clear(LivingEntity entity);

    /** The mob it is drawn as on this server, or null. */
    @Nullable EntityType<?> get(LivingEntity entity);

    /**
     * To this player, this entity is them: their game leaves it out while they look out of it, and draws
     * it in place of their own figure when they look on from outside, with F5. For a player put behind a
     * mob's eyes, who should see the very mob they are and not the inside of its head. Only what this one
     * player is drawn, and only on their own screen: hide the player from everybody else yourself.
     *
     * <p>Say it before the entity is sent to them, or it is drawn round their eyes until they hear. Lasts
     * until told otherwise or they leave. Null for themselves again. Nothing happens where
     * {@link #canInhabit} is false, and there the entity is best not sent to them at all. New in 15.64.1.
     */
    void inhabit(ServerPlayer player, @Nullable Entity body);

    /** Whether this player's client can be told so. New in 15.64.1. */
    boolean canInhabit(ServerPlayer player);
}
