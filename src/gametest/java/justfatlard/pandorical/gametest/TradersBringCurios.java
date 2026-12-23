package justfatlard.pandorical.gametest;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.fabricmc.fabric.api.resource.v1.pack.PackActivationType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.wanderingtrader.WanderingTrader;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffers;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A wandering trader is as vanilla while no mod has a curio for him, and brings exactly one, first in
 * his list, once any has; an entry of a mod that is absent costs the others nothing. The curios come in
 * a pack turned on part way, so one world sees both.
 */
public final class TradersBringCurios implements FabricClientGameTest, ModInitializer {
	/** Two he buys, two uncommon and five common. */
	private static final int VANILLA_OFFERS = 9;
	private static final Set<Item> CURIOS = Set.of(Items.STICK, Items.BONE);

	@Override
	public void onInitialize() {
		FabricLoader.getInstance().getModContainer("pandorical-gametest").ifPresent(mod ->
			ResourceLoader.registerBuiltinPack(Identifier.fromNamespaceAndPath("pandorical-gametest", "curios"),
				"resourcepacks/curios", mod, PackActivationType.NORMAL));
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			world.getConnection().waitForChunksRender();
			// In the suite's shared client other mods' curios are here from the start.
			int others = server.computeOnServer(TradersBringCurios::curios);
			int before = VANILLA_OFFERS + (others > 0 ? 1 : 0);
			for (MerchantOffers offers : traders(server, 20)) {
				check(offers.size() == before, "with " + others + " curios, a trader has " + offers.size() + " offers, not " + before);
				check(offers.stream().noneMatch(offer -> CURIOS.contains(offer.getResult().getItem())), "a trader has a curio no pack gave him");
			}

			turn(context, server, true, others + 2);
			Set<Item> seen = new HashSet<>();
			for (MerchantOffers offers : traders(server, others == 0 ? 40 : 200)) {
				check(offers.size() == VANILLA_OFFERS + 1, "with curios installed, a trader has " + offers.size() + " offers");
				check(offers.stream().skip(1).noneMatch(offer -> CURIOS.contains(offer.getResult().getItem())), "a curio is not first in the list, or there are two");
				Item first = offers.getFirst().getResult().getItem();
				if (others == 0) check(CURIOS.contains(first), "the first offer is " + first + ", not a curio");
				seen.add(first);
			}
			check(seen.containsAll(CURIOS), "only these curios turned up: " + seen);

			turn(context, server, false, others);
			for (MerchantOffers offers : traders(server, 20)) {
				check(offers.size() == before, "with the curios gone again, a trader has " + offers.size() + " offers, not " + before);
			}
		}
		System.out.println("[pandorical test] PASSED TradersBringCurios");
	}

	private static int curios(MinecraftServer server) {
		return server.registryAccess().lookupOrThrow(Registries.VILLAGER_TRADE).get(Curios.CURIOS).map(set -> set.size()).orElse(0);
	}

	private static void turn(ClientGameTestContext context, TestServerContext server, boolean on, int expected) {
		server.runOnServer(s -> {
			List<String> packs = new ArrayList<>(s.getPackRepository().getSelectedIds());
			String pack = s.getPackRepository().getAvailableIds().stream().filter(id -> id.contains("pandorical-gametest") && id.contains("curios"))
				.findFirst().orElseThrow(() -> new AssertionError("no curio pack among " + s.getPackRepository().getAvailableIds()));
			if (on) packs.add(pack);
			else packs.remove(pack);
			s.reloadResources(packs);
		});
		for (int tries = 0; tries < 200; tries++) {
			if (server.computeOnServer(TradersBringCurios::curios) == expected) return;
			context.waitTick();
		}
		throw new AssertionError(server.computeOnServer(TradersBringCurios::curios) + " curios after the reload, not " + expected);
	}

	private static List<MerchantOffers> traders(TestServerContext server, int count) {
		return server.computeOnServer(s -> {
			List<MerchantOffers> all = new ArrayList<>();
			for (int i = 0; i < count; i++) {
				WanderingTrader trader = EntityTypes.WANDERING_TRADER.create(s.overworld(), EntitySpawnReason.COMMAND);
				trader.snapTo(BlockPos.ZERO.getX(), 100, 0, 0, 0);
				all.add(trader.getOffers());
			}
			return all;
		});
	}

	private static void check(boolean holds, String what) {
		if (!holds) throw new AssertionError(what);
	}
}
