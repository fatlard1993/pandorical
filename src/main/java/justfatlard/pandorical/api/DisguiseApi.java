package justfatlard.pandorical.api;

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
}
