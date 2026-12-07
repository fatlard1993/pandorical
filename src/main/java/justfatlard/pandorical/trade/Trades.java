package justfatlard.pandorical.trade;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;

import justfatlard.pandorical.api.TradeApi;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/** The one trade screen provided, if any. */
public final class Trades implements TradeApi {
    public static final Trades INSTANCE = new Trades();

    private volatile @Nullable Provider provider;

    private Trades() {}

    @Override
    public void provide(Provider provider) {
        this.provider = provider;
    }

    @Override
    public boolean available(ServerPlayer player) {
        Provider p = this.provider;
        return p != null && player != null && !player.isRemoved() && p.canShow(player);
    }

    @Override
    public boolean offer(ServerPlayer player, Component from, List<ItemStack> items, Consumer<Boolean> done) {
        if (!available(player)) return false;
        this.provider.offer(player, from, items, done);
        return true;
    }

    @Override
    public boolean show(ServerPlayer player, Component from, List<ItemStack> items, Consumer<Boolean> done) {
        Provider p = this.provider;
        if (p == null || player == null || player.isRemoved() || !p.canShowOnly(player)) return false;
        p.show(player, from, items, done);
        return true;
    }

    @Override
    public boolean trade(ServerPlayer player, Component from, List<ItemStack> gives, Component wants,
            Predicate<List<ItemStack>> enough, Consumer<@Nullable List<ItemStack>> done) {
        if (!available(player)) return false;
        this.provider.trade(player, from, gives, wants, enough, done);
        return true;
    }

    @Override
    public void close(ServerPlayer player) {
        Provider p = this.provider;
        if (p != null && player != null) p.close(player);
    }
}
