package justfatlard.pandorical.mixin;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.npc.wanderingtrader.WanderingTrader;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.item.trading.TradeSet;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A wandering trader brings one curio besides his usual stock, drawn from whatever the mods installed
 * have put in the tag {@code #pandorical:wandering_trader/curio}. First in his list, since the trade
 * screen shows seven rows and his usual stock is nine.
 */
@Mixin(WanderingTrader.class)
public abstract class WanderingTraderCurioMixin extends AbstractVillager {
	@Unique
	private static final ResourceKey<TradeSet> PANDORICAL$CURIO = ResourceKey.create(Registries.TRADE_SET,
		Identifier.fromNamespaceAndPath("pandorical", "wandering_trader/curio"));

	private WanderingTraderCurioMixin(EntityType<? extends AbstractVillager> type, Level level) {
		super(type, level);
	}

	/** At the tail, so a mod that cancels the usual stock to give a trader its own gives him no curio either. */
	@Inject(method = "updateTrades", at = @At("TAIL"))
	private void pandorical$bringCurio(ServerLevel level, CallbackInfo ci) {
		MerchantOffers curio = new MerchantOffers();
		this.addOffersFromTradeSet(level, curio, PANDORICAL$CURIO);
		this.getOffers().addAll(0, curio);
	}
}
