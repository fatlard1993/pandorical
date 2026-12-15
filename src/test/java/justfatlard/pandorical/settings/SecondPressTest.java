package justfatlard.pandorical.settings;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SecondPressTest {
	private final UUID alex = UUID.randomUUID(), sam = UUID.randomUUID();

	@Test
	void theFirstPressOnlyArms() {
		SecondPress presses = new SecondPress();
		assertFalse(presses.press(alex, "rex"));
		assertTrue(presses.armed(alex, "rex"));
		assertTrue(presses.press(alex, "rex"));
		assertFalse(presses.armed(alex, "rex"));
	}

	@Test
	void pressingAnotherRowMovesTheArming() {
		SecondPress presses = new SecondPress();
		presses.press(alex, "rex");
		assertFalse(presses.press(alex, "cow"));
		assertFalse(presses.armed(alex, "rex"));
		assertFalse(presses.press(alex, "rex"));
	}

	@Test
	void anythingElseDisarms() {
		SecondPress presses = new SecondPress();
		presses.press(alex, "rex");
		presses.forget(alex);
		assertFalse(presses.press(alex, "rex"));
	}

	@Test
	void eachPlayerArmsTheirOwn() {
		SecondPress presses = new SecondPress();
		presses.press(alex, "rex");
		assertFalse(presses.press(sam, "rex"));
		assertTrue(presses.press(alex, "rex"));
	}
}
