package justfatlard.pandorical.gametest;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SmokeDashTest {
	@Test
	void aDashBetweenWordsIsOne() {
		assertTrue(Smoke.DASH.matcher("Mailbox — home").find());
		assertTrue(Smoke.DASH.matcher("Mailbox - home").find());
	}

	@Test
	void aDashBeforeWhatTheGameFillsInIsOne() {
		assertTrue(Smoke.DASH.matcher("Mailbox - %s").find());
		assertTrue(Smoke.DASH.matcher("built in %2$s - %3$s chose the plans").find());
	}

	@Test
	void aHyphenInsideAWordOrANumberIsNot() {
		assertFalse(Smoke.DASH.matcher("a well-built door").find());
		assertFalse(Smoke.DASH.matcher("from 1 - 5").find());
	}
}
