package justfatlard.pandorical.settings;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ReadmeForPlayersTest {
	private static List<String> texts(List<ModCatalog.Line> lines) {
		return lines.stream().map(ModCatalog.Line::text).toList();
	}

	@Test
	void stopsAtTheOwnersHeading() {
		List<ModCatalog.Line> lines = ModCatalog.flatten("""
			# Toy

			Sharks leave you alone.

			## Spawning

			In warm seas.

			## For server owners

			Server-side; Pandorical carries the client's half.

			### Development

			Run ./gradlew build.
			""");
		assertEquals(List.of("Toy", "Sharks leave you alone.", "Spawning", "In warm seas."), texts(ModCatalog.forPlayers(lines)));
	}

	@Test
	void theHeadingIsMatchedWhateverItsCase() {
		List<ModCatalog.Line> lines = ModCatalog.flatten("Play.\n\n## For Server Owners\n\nKeys.\n");
		assertEquals(List.of("Play."), texts(ModCatalog.forPlayers(lines)));
	}

	@Test
	void aClientModStopsAtItsSetUpHeading() {
		List<ModCatalog.Line> lines = ModCatalog.flatten("Bars beside the hotbar.\n\n## Setting it up\n\nClient-side only.\n");
		assertEquals(List.of("Bars beside the hotbar."), texts(ModCatalog.forPlayers(lines)));
	}

	@Test
	void aReadmeWithoutOneIsWhole() {
		List<ModCatalog.Line> lines = ModCatalog.flatten("Play.\n\n## Settings\n\nKeys.\n");
		assertEquals(texts(lines), texts(ModCatalog.forPlayers(lines)));
	}

	@Test
	void onlyASectionHeadingCounts() {
		List<ModCatalog.Line> lines = ModCatalog.flatten("Play.\n\n### For server owners\n\nStill play.\n");
		assertEquals(texts(lines), texts(ModCatalog.forPlayers(lines)));
	}
}
