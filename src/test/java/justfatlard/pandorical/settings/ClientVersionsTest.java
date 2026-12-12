package justfatlard.pandorical.settings;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ClientVersionsTest {

	@Test
	void anOlderClientIsBehind() {
		assertTrue(ClientVersions.behind("15.46.0", "15.49.0"));
		assertTrue(ClientVersions.behind("15.9.0", "15.10.0"));
		assertTrue(ClientVersions.behind("14.99.9", "15.0.0"));
	}

	@Test
	void theSameOrNewerIsNot() {
		assertFalse(ClientVersions.behind("15.49.0", "15.49.0"));
		assertFalse(ClientVersions.behind("15.50.0", "15.49.0"));
	}

	@Test
	void whatCannotBeReadIsNotCalledBehind() {
		assertFalse(ClientVersions.behind("", "15.49.0"));
		assertFalse(ClientVersions.behind("15.46.0", "unknown"));
	}
}
