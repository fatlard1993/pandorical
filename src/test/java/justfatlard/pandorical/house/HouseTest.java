package justfatlard.pandorical.house;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class HouseTest {
	private static final String FILE = """
		{
		  "name": "The house",
		  "overview": ["Nothing here punishes you for playing."],
		  "notes": {
		    "2026-12-14": ["The brief comes in groups."],
		    "2026-12-01": ["We moved to Minecraft 26.4.", "Backups run hourly."]
		  },
		  "mods": { "web-map": "The map is at map.example.net." },
		  "groups": { "simple-voice-chat": "Together", "blank": " " }
		}
		""";

	@Test
	void readsEveryPart() {
		House.Data house = House.parse(FILE);
		assertEquals("The house", house.name());
		assertEquals(List.of("Nothing here punishes you for playing."), house.overview());
		assertEquals(Map.of("web-map", List.of("The map is at map.example.net.")), house.mods());
		assertEquals(Map.of("simple-voice-chat", "Together"), house.groups());
	}

	@Test
	void notesAreDatedOldestFirst() {
		House.Data house = House.parse(FILE);
		assertEquals("2026-12-14", house.latest());
		assertEquals(List.of("We moved to Minecraft 26.4.", "Backups run hourly.", "The brief comes in groups."), house.notesAfter(null));
	}

	@Test
	void aReturningPlayerHearsOnlyWhatCameAfter() {
		House.Data house = House.parse(FILE);
		assertEquals(List.of("The brief comes in groups."), house.notesAfter("2026-12-01"));
		assertEquals(List.of(), house.notesAfter("2026-12-14"));
	}

	@Test
	void aKeyNamingNoLoadedModIsAStray() {
		House.Data house = House.parse(FILE);
		assertEquals(List.of("web-map"), House.strays(house, Set.of("simple-voice-chat", "blank")::contains));
		assertEquals(List.of(), House.strays(house, Set.of("web-map", "simple-voice-chat")::contains));
	}

	@Test
	void anEmptyFileIsAServerWithNothingToAdd() {
		House.Data house = House.parse("{}");
		assertEquals(House.DEFAULT_NAME, house.name());
		assertEquals(List.of(), house.overview());
		assertNull(house.latest());
	}
}
