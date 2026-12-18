package justfatlard.pandorical.client.content;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class SlabStandInTest {

	private static final String TYPE = "type:e:top,bottom,double";

	@Test
	void aSlabWithBothOfASlabsPropertiesIsOne() {
		assertTrue(SlabStandIn.fits(true, List.of(TYPE, "waterlogged:b:2")));
		assertTrue(SlabStandIn.fits(false, List.of("powered:b:2", TYPE, "waterlogged:b:2")));
	}

	@Test
	void aSlabShapeWithNoWaterIsNot() {
		// Minicraft's miniature: built as a slab it gains waterlogged and twice the server's states.
		List<String> miniature = List.of("carries_signal:b:2", "chip:b:2", "facing:e:north,south,west,east",
			"handled:b:2", "light:i:0:15", "powered:b:2", TYPE);
		assertFalse(SlabStandIn.fits(true, miniature));
		assertFalse(SlabStandIn.fits(false, miniature));
	}

	@Test
	void aWaterloggedBlockWithoutASlabTypeIsNot() {
		assertFalse(SlabStandIn.fits(false, List.of("facing:e:north,south,west,east", "waterlogged:b:2")));
	}

	@Test
	void aServerNamingNoPropertiesIsTakenAtItsBasesWord() {
		assertTrue(SlabStandIn.fits(true, List.of()));
		assertFalse(SlabStandIn.fits(false, List.of()));
	}
}
