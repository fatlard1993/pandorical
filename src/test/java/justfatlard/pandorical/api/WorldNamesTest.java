package justfatlard.pandorical.api;

import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class WorldNamesTest {
	private static Identifier world(String path) {
		return Identifier.fromNamespaceAndPath("some-mod", path);
	}

	@Test
	void theGamesWorldsHaveTheirNames() {
		assertEquals("the Overworld", WorldNames.fallback(Identifier.withDefaultNamespace("overworld")));
		assertEquals("the Nether", WorldNames.fallback(Identifier.withDefaultNamespace("the_nether")));
		assertEquals("the End", WorldNames.fallback(Identifier.withDefaultNamespace("the_end")));
	}

	@Test
	void anUnnamedWorldReadsAsItsIdInWordsWithTheOnce() {
		assertEquals("the pocket", WorldNames.fallback(world("pocket")));
		assertEquals("the deep dark", WorldNames.fallback(world("the_deep_dark")));
	}

	@Test
	void anotherModsOverworldIsNotTheGames() {
		assertEquals("the overworld", WorldNames.fallback(world("overworld")));
	}
}
