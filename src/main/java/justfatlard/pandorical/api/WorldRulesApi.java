package justfatlard.pandorical.api;

/**
 * Small rules of the world, each as vanilla has it unless a mod asks otherwise, and each one ops can
 * turn from Pandorical's page of the mod menu, which outranks what any mod asked for. The last call
 * wins among mods. All are the server's alone: a vanilla client sees the same world, but for the one
 * label {@link #tooExpensive} names.
 */
public interface WorldRulesApi {
    /**
     * Whether rain brings crops on faster, when no op has chosen: a crop under open sky in the rain gets
     * extra random ticks, on the terms it already grows by, so light and moisture still decide. What
     * counts as a crop is the block tag {@code #pandorical:rain_grown}, which a mod adds to with a tag
     * file and no dependency.
     */
    void rainGrowth(boolean byDefault);

    /**
     * Whether a mob that dies with no player's hand in it, to a fall, lava, a golem or a trapdoor, drops a
     * share of the XP a player's kill would, when no op has chosen. Deaths vanilla already pays for are
     * left to vanilla.
     */
    void unattendedKillXp(boolean byDefault);

    /**
     * Whether a player may put anything at all on their head, a block, a tool, a fish, when no op has
     * chosen, by placing it in the helmet slot of their inventory. Shift-clicking still sends only
     * what is made to be worn there.
     */
    void wearAnything(boolean byDefault);

    /**
     * Whether an anvil refuses work of 40 levels or more as Too Expensive, when no op has chosen: true
     * is vanilla's way. With it false the work is done at its full price, which prior work still
     * raises with every job; a stack in the first slot is still refused, since enchanting it would
     * enchant every item in it for one book. A vanilla client can take the result, but its anvil
     * screen still says Too Expensive! where the price would be.
     */
    void tooExpensive(boolean byDefault);

    /**
     * Something worn that a piglin should take for gold, as it does gold armour, though it is not in
     * {@code #pandorical:worn_as_gold}: for an item whose gold is in what it holds rather than what it
     * is. That tag already has everything piglins love, an ingot or a block of gold among them, and a
     * mod adds a plain item to it with a tag file and no dependency. Not a rule ops turn: always on.
     */
    void wornAsGold(java.util.function.Predicate<net.minecraft.world.item.ItemStack> isGold);

    /**
     * What something worn counts as besides itself, for an item that carries what it is worn as in
     * its data rather than in what it is: worn, it is treated as each stack the answer gives wherever
     * the game asks what is worn by item or tag. A carved pumpkin hides the wearer's gaze from
     * endermen and the creaking, a turtle shell gives its breath above water, gold armour keeps
     * piglins friendly, and an anvil puts on it what it would put on any of them. Held, the same
     * answer is asked of it: counting as a sword, it sweeps as one, and an enchanting table offers
     * it a sword's enchantments. Most of the rest is
     * read from components the item can carry itself: armour, durability and enchantments from
     * {@code attribute_modifiers}, {@code max_damage} and {@code enchantments}, and a mob's head's
     * halved sight from {@code mob_visibility}. Asked often, of anything worn: answer quickly, and with
     * an empty list for what is not yours. Not a rule ops turn: always on.
     */
    void wornAs(java.util.function.Function<net.minecraft.world.item.ItemStack, java.util.List<net.minecraft.world.item.ItemStack>> countsAs);
}
