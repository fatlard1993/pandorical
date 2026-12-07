package justfatlard.pandorical.api;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * A trade screen some other mod draws, for whatever hands players things: a program's {@code give}
 * and {@code trade} steps, a demo's guide. Pandorical has no trade screen of its own; a mod that has
 * one (Player Trade) {@link #provide}s it, and without one every caller hands things over its own way.
 *
 * <p>Whatever is offered is the caller's, taken out of its hands before the offer is made: on an
 * accepted offer or a finished trade the provider puts it in the player's inventory; on a refusal, a
 * screen closed, a player gone or {@link #close}, the provider has moved none of it and the caller
 * puts it back. Every callback is called once, on the server thread.
 */
public interface TradeApi {

    /** A mod's trade screen. */
    interface Provider {
        /** Whether this player can be shown the screen now: their client draws it, and they are free to trade. */
        boolean canShow(ServerPlayer player);

        /**
         * Whether this player can be shown an offer that moves nothing, as {@link #show} is: one barred from
         * trading for what they hold (things on loan) can still be shown what they would be handed.
         */
        default boolean canShowOnly(ServerPlayer player) {
            return canShow(player);
        }

        /** A one-sided offer: these items, the player's to accept or turn down. */
        void offer(ServerPlayer player, Component from, List<ItemStack> items, Consumer<Boolean> done);

        /**
         * What the caller will hand over, shown as an offer to accept, the provider moving none of it:
         * accepted, the caller hands it over its own way (a kit worn as well as carried).
         */
        void show(ServerPlayer player, Component from, List<ItemStack> items, Consumer<Boolean> done);

        /**
         * A two-sided trade: {@code gives} on the other side, the player's side theirs to fill, and the
         * other side accepting once {@code enough} holds of what they put in. Finished, the player gets
         * {@code gives} and {@code done} what they put in; called off, they keep their own and
         * {@code done} gets null.
         *
         * @param wants what is asked for, shown to the player
         */
        void trade(ServerPlayer player, Component from, List<ItemStack> gives, Component wants,
            Predicate<List<ItemStack>> enough, Consumer<@Nullable List<ItemStack>> done);

        /** Takes this player's offer or trade off their screen, as refused. No-op without one. */
        void close(ServerPlayer player);
    }

    /** Called by the mod with the screen, once, as it starts. A later call replaces the earlier. */
    void provide(Provider provider);

    /** Whether a trade screen can be shown to this player: a mod provides one, and the player can see it now. */
    boolean available(ServerPlayer player);

    /** Offers on the provided screen; false, with nothing done, where {@link #available} is not. */
    boolean offer(ServerPlayer player, Component from, List<ItemStack> items, Consumer<Boolean> done);

    /**
     * Shows on the provided screen what the caller will hand over itself; false, with nothing done, where
     * the screen cannot be shown. Shown to a player whose things are on loan too, as it moves none of them.
     */
    boolean show(ServerPlayer player, Component from, List<ItemStack> items, Consumer<Boolean> done);

    /** Trades on the provided screen; false, with nothing done, where {@link #available} is not. */
    boolean trade(ServerPlayer player, Component from, List<ItemStack> gives, Component wants,
        Predicate<List<ItemStack>> enough, Consumer<@Nullable List<ItemStack>> done);

    /** Takes this player's offer or trade off their screen, as refused. */
    void close(ServerPlayer player);
}
