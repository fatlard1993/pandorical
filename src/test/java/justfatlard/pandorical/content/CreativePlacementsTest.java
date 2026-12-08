package justfatlard.pandorical.content;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import justfatlard.pandorical.protocol.CreativePlacementsConfigS2C.Entry;
import org.junit.jupiter.api.Test;

class CreativePlacementsTest {

	private static List<Entry> plan(List<String> tab, String... synced) {
		Map<String, List<String>> tabs = new LinkedHashMap<>();
		tabs.put("minecraft:redstone_blocks", tab);
		return CreativePlacements.plan(tabs, Set.of(synced));
	}

	@Test
	void eachAfterTheVanillaItemBeforeIt() {
		assertEquals(List.of(new Entry("minecraft:redstone_blocks", "m:wooden_rail", "minecraft:activator_rail")),
			plan(List.of("minecraft:rail", "minecraft:activator_rail", "m:wooden_rail", "minecraft:minecart"), "m:wooden_rail"));
	}

	@Test
	void aRunFollowsItsOwnFirst() {
		assertEquals(List.of(
				new Entry("minecraft:redstone_blocks", "m:a", "minecraft:rail"),
				new Entry("minecraft:redstone_blocks", "m:b", "m:a")),
			plan(List.of("minecraft:rail", "m:a", "m:b"), "m:a", "m:b"));
	}

	@Test
	void passesOverWhatTheClientCannotHave() {
		assertEquals(List.of(new Entry("minecraft:redstone_blocks", "m:a", "minecraft:rail")),
			plan(List.of("minecraft:rail", "other:unsynced", "m:a"), "m:a"));
	}

	@Test
	void firstInTheTabComesAfterNothing() {
		assertEquals(List.of(new Entry("minecraft:redstone_blocks", "m:a", "")),
			plan(List.of("m:a", "minecraft:rail"), "m:a"));
	}

	@Test
	void anItemListedTwiceIsPlacedOnce() {
		assertEquals(List.of(new Entry("minecraft:redstone_blocks", "m:a", "minecraft:rail")),
			plan(List.of("minecraft:rail", "m:a", "minecraft:lever", "m:a"), "m:a"));
	}

	@Test
	void unsyncedItemsAreNotSent() {
		assertEquals(List.of(), plan(List.of("minecraft:rail", "minecraft:lever")));
	}
}
