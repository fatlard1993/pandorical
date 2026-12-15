package justfatlard.pandorical.client.ambience;

import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StrandsTest {
	private static Identifier at(String path) {
		return Identifier.fromNamespaceAndPath("emerald-armor-justfatlard", path);
	}

	@Test
	void aStrandIsAFileInTheAmbienceFolder() {
		assertTrue(Strands.in("ambience").isIncluded(at("ambience/cave/drip.json")));
	}

	@Test
	void theWornSoundsFolderIsNotTakenForStrands() {
		assertFalse(Strands.in("ambience").isIncluded(at("ambience_worn/emerald_armor.json")));
		assertTrue(Strands.in("ambience_worn").isIncluded(at("ambience_worn/emerald_armor.json")));
	}

	@Test
	void onlyJsonFilesAreRead() {
		assertFalse(Strands.in("ambience").isIncluded(at("ambience/cave/notes.txt")));
	}
}
