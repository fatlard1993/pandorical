package justfatlard.pandorical.api;

import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;

/**
 * A ring worn round the top of a creature's head: a flower crown, a circlet, a halo of holly. It is
 * fitted to whatever head the creature's model has, any mod's included, so one picture serves every
 * mob, grown or young. Drawn over wool, armour and an {@link EntityOverlayApi overlay}, and beside
 * them rather than in place of any.
 *
 * <p>The picture is 64 by 8. Its top three rows lie flat on the head, the outer edge first; the next
 * three hang down its sides, the rim first; the last two are not drawn. Each side of a head starts
 * eight pixels along from the last, so a pattern that repeats every sixteen meets itself all round.
 *
 * <p>Reaches everyone tracking the creature, now or later; a player whose client cannot draw it is
 * sent nothing. Forgotten when the entity unloads: {@link #set} it again when it loads.
 */
public interface HeadRingApi {
	/** @param texture full texture id including extension, e.g. {@code mymod:textures/entity/circlet.png} */
	void set(Entity entity, Identifier texture);

	/** No-op if none is set. */
	void clear(Entity entity);
}
