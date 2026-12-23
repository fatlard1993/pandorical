package justfatlard.pandorical.gametest;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * For a mod's test of what it adds to one of the game's gift or barter tables: the table rolled many times
 * as the game rolls it, beside the game's own copy of it.
 */
public final class LootFinds {
	private LootFinds() {}

	/** How many standard deviations a count may stray. The rolls are seeded, so a pass stays a pass. */
	private static final double STRAY = 5;

	/**
	 * What is wrong with the table, or an empty string: it no longer gives what the game's own gives, as
	 * often, or a find of {@code chances} (a count and an id, {@code "4 a-mod:arrow"}, to its chance a roll)
	 * does not turn up at its chance. Other mods' finds are left alone.
	 */
	public static String wrong(ServerLevel level, BlockPos at, ResourceKey<LootTable> table, Map<String, Double> chances, int times) {
		Map<String, Integer> vanilla = count(rolls(level, at, table, vanilla(level, table), times));
		Map<String, Integer> found = count(rolls(level, at, table, level.getServer().reloadableRegistries().getLootTable(table), times));
		for (Map.Entry<String, Integer> own : vanilla.entrySet()) {
			int now = found.getOrDefault(own.getKey(), 0);
			if (Math.abs(now - own.getValue()) > STRAY * Math.sqrt(now + own.getValue())) {
				return table.identifier() + " gave " + own.getKey() + " " + now + " times in " + times + ", the game's own " + own.getValue();
			}
		}
		for (Map.Entry<String, Double> find : chances.entrySet()) {
			double expected = times * find.getValue();
			int now = found.getOrDefault(find.getKey(), 0);
			if (Math.abs(now - expected) > STRAY * Math.sqrt(expected)) {
				return table.identifier() + " gave " + find.getKey() + " " + now + " times in " + times + ", not about " + Math.round(expected) + ": " + found;
			}
		}
		return "";
	}

	/** Everything the table gives in {@code times} rolls. */
	public static List<ItemStack> rolls(ServerLevel level, BlockPos at, ResourceKey<LootTable> table, int times) {
		return rolls(level, at, table, level.getServer().reloadableRegistries().getLootTable(table), times);
	}

	/** What the table gives that the game's own cannot, by count and id. */
	public static Map<String, Integer> strangers(ServerLevel level, BlockPos at, ResourceKey<LootTable> table, int times) {
		Map<String, Integer> found = count(rolls(level, at, table, times));
		found.keySet().removeAll(count(rolls(level, at, table, vanilla(level, table), times)).keySet());
		return found;
	}

	private static List<ItemStack> rolls(ServerLevel level, BlockPos at, ResourceKey<LootTable> key, LootTable table, int times) {
		boolean barter = key == BuiltInLootTables.PIGLIN_BARTERING;
		Entity giver = (barter ? EntityTypes.PIGLIN : EntityTypes.CAT).create(level, EntitySpawnReason.COMMAND);
		giver.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
		LootParams.Builder params = new LootParams.Builder(level).withParameter(LootContextParams.THIS_ENTITY, giver);
		LootParams rolled = barter ? params.create(LootContextParamSets.PIGLIN_BARTER)
			: params.withParameter(LootContextParams.ORIGIN, giver.position()).create(LootContextParamSets.GIFT);
		RandomSource random = RandomSource.create(key.identifier().hashCode());
		List<ItemStack> given = new ArrayList<>();
		for (int i = 0; i < times; i++) {
			for (ItemStack stack : table.getRandomItems(rolled, random)) if (!stack.isEmpty()) given.add(stack);
		}
		return given;
	}

	private static Map<String, Integer> count(List<ItemStack> stacks) {
		Map<String, Integer> counts = new TreeMap<>();
		for (ItemStack stack : stacks) counts.merge(stack.getCount() + " " + BuiltInRegistries.ITEM.getKey(stack.getItem()), 1, Integer::sum);
		return counts;
	}

	private static LootTable vanilla(ServerLevel level, ResourceKey<LootTable> key) {
		String file = "data/minecraft/loot_table/" + key.identifier().getPath() + ".json";
		// Out of the game's own jar: by class path, a mod's file at the same path is found first.
		Path own = FabricLoader.getInstance().getModContainer("minecraft").flatMap(game -> game.findPath(file))
			.orElseThrow(() -> new AssertionError("the game has no " + file));
		try (InputStream in = Files.newInputStream(own)) {
			return LootTable.DIRECT_CODEC.parse(RegistryOps.create(JsonOps.INSTANCE, level.getServer().reloadableRegistries().lookup()),
				JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8))).getOrThrow(AssertionError::new);
		} catch (IOException e) {
			throw new AssertionError(e);
		}
	}
}
