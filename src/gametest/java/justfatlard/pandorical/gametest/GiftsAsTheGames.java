package justfatlard.pandorical.gametest;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootTable;

import java.util.List;
import java.util.Map;

/**
 * The tables the suite's mods add finds to give everything the game's own give, as often, whichever of those
 * mods are here, and nothing else when none is.
 */
public final class GiftsAsTheGames implements FabricClientGameTest {
	private static final List<ResourceKey<LootTable>> TABLES = List.of(
		BuiltInLootTables.SNIFFER_DIGGING, BuiltInLootTables.CAT_MORNING_GIFT, BuiltInLootTables.PIGLIN_BARTERING,
		BuiltInLootTables.BUTCHER_GIFT, BuiltInLootTables.FLETCHER_GIFT, BuiltInLootTables.LIBRARIAN_GIFT);

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			world.getConnection().waitForChunksRender();
			String wrong = world.getServer().computeOnServer(s -> wrong(s.overworld(), world.getConnection().getServerPlayer().blockPosition()));
			if (!wrong.isEmpty()) throw new AssertionError(wrong);
		}
		System.out.println("[pandorical test] PASSED GiftsAsTheGames");
	}

	private static String wrong(ServerLevel level, BlockPos at) {
		boolean alone = FabricLoader.getInstance().getAllMods().stream().noneMatch(mod ->
			!mod.getMetadata().getId().startsWith("pandorical") && mod.getMetadata().getDependencies().stream().anyMatch(needs -> needs.getModId().equals("pandorical")));
		for (ResourceKey<LootTable> table : TABLES) {
			String wrong = LootFinds.wrong(level, at, table, Map.of(), 4_000);
			if (!wrong.isEmpty()) return wrong;
			if (!alone) continue;
			Map<String, Integer> strangers = LootFinds.strangers(level, at, table, 4_000);
			if (!strangers.isEmpty()) return "with no mod adding to it, " + table.identifier() + " gave " + strangers;
		}
		return "";
	}
}
