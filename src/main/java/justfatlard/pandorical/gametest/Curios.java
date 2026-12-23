package justfatlard.pandorical.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Unit;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.wanderingtrader.WanderingTrader;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.VillagerTrade;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** For a mod's test of the curio it gives wandering traders: the offers its trade makes, as a trader would make them. */
public final class Curios {
	private Curios() {}

	public static final TagKey<VillagerTrade> CURIOS = TagKey.create(Registries.VILLAGER_TRADE,
		Identifier.fromNamespaceAndPath("pandorical", "wandering_trader/curio"));

	/**
	 * {@code times} offers of one curio, each made afresh; fewer if the trade declined to be made.
	 * Throws if the trade does not exist, is not in the curio tag, or asks for anything but emeralds.
	 */
	public static List<MerchantOffer> offers(ServerLevel level, BlockPos at, String trade, int times) {
		Holder<VillagerTrade> holder = trade(level, trade);
		if (!holder.is(CURIOS)) throw new AssertionError(trade + " is not in #" + CURIOS.location());
		WanderingTrader trader = EntityTypes.WANDERING_TRADER.create(level, EntitySpawnReason.COMMAND);
		trader.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
		List<MerchantOffer> made = new ArrayList<>();
		for (int i = 0; i < times; i++) {
			LootContext context = new LootContext.Builder(new LootParams.Builder(level)
				.withParameter(LootContextParams.ORIGIN, trader.position())
				.withParameter(LootContextParams.THIS_ENTITY, trader)
				.withParameter(LootContextParams.ADDITIONAL_COST_COMPONENT_ALLOWED, Unit.INSTANCE)
				.create(LootContextParamSets.VILLAGER_TRADE)).create(Optional.empty());
			MerchantOffer offer = holder.value().getOffer(context);
			if (offer == null) continue;
			if (!offer.getBaseCostA().is(Items.EMERALD)) throw new AssertionError(trade + " asks for " + offer.getBaseCostA());
			if (offer.getResult().isEmpty()) throw new AssertionError(trade + " gives nothing");
			made.add(offer);
		}
		return made;
	}

	private static Holder<VillagerTrade> trade(ServerLevel level, String trade) {
		return level.registryAccess().lookupOrThrow(Registries.VILLAGER_TRADE)
			.get(ResourceKey.create(Registries.VILLAGER_TRADE, Identifier.parse(trade)))
			.orElseThrow(() -> new AssertionError("no trade " + trade));
	}
}
