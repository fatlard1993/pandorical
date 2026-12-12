package justfatlard.pandorical.api;

import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.enchantment.Enchantment;

/**
 * Swings drawn another way: whoever swings a stack a style covers, a player or a mob, is drawn
 * swinging in that style by every client that {@link #canSee} it, in first person and third. Only
 * the drawing changes; the swing's length, mining and attacks are the game's. Everyone else sees
 * the game's own swing, so give the item a longer attack animation as well if the swing should
 * feel slower to them too.
 *
 * <p>Declared at mod init, for the whole server, and told to each player as they arrive. Declared
 * later, it reaches the players already there too. The first rule that covers a stack wins, in the
 * order declared.
 *
 * <p>New in 15.49.
 */
public interface SwingStyleApi {

	/** Swings of any stack carrying this enchantment. */
	void style(ResourceKey<Enchantment> enchantment, SwingStyle style);

	/** Swings of any item in this tag. */
	void style(TagKey<Item> items, SwingStyle style);

	/** Whether this player's client draws swings in their styles. */
	boolean canSee(ServerPlayer player);
}
