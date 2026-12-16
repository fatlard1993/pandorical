package justfatlard.pandorical.house;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class HouseTest {
	private static final String README = """
		# The house

		Nothing here punishes you for playing.

		The map is at [map.example.net](https://map.example.net).

		## News

		- 2026-12-14: The brief comes in groups.
		- 2026-12-01: We moved to Minecraft 26.4.
		- 2026-12-01: Backups run hourly.
		- Sometime soon, a new world.

		## For server owners

		    ender import gist:abc --server

		Players never read this part.
		""";

	@Test
	void readsWhatAPlayerIsShown() {
		House.Data house = House.parse(README);
		assertEquals("The house", house.name());
		assertEquals(List.of("Nothing here punishes you for playing.", "The map is at map.example.net."), house.overview());
	}

	@Test
	void newsIsDatedOldestFirst() {
		House.Data house = House.parse(README);
		assertEquals("2026-12-14", house.latest());
		assertEquals(List.of("We moved to Minecraft 26.4.", "Backups run hourly.", "The brief comes in groups."), house.notesAfter(null));
	}

	@Test
	void aReturningPlayerHearsOnlyWhatCameAfter() {
		House.Data house = House.parse(README);
		assertEquals(List.of("The brief comes in groups."), house.notesAfter("2026-12-01"));
		assertEquals(List.of(), house.notesAfter("2026-12-14"));
	}

	@Test
	void newsWithNoDateIsSaidNowhereAndNamed() {
		assertEquals(List.of("Sometime soon, a new world."), House.parse(README).undated());
	}

	@Test
	void whatIsForServerOwnersIsNoPartOfIt() {
		House.Data house = House.parse(README);
		assertEquals(false, house.overview().stream().anyMatch(line -> line.contains("ender import") || line.contains("never read")));
	}

	@Test
	void aPackReadmeThatIsAllSettingUpIsAServerWithNothingToAdd() {
		House.Data house = House.parse("# justfatpack-client\n\n## Setting it up\n\nImport the pack.\n");
		assertEquals(List.of(), house.overview());
	}

	@Test
	void anEmptyReadmeIsAServerWithNothingToAdd() {
		House.Data house = House.parse("");
		assertEquals(House.DEFAULT_NAME, house.name());
		assertEquals(List.of(), house.overview());
		assertNull(house.latest());
	}
}
