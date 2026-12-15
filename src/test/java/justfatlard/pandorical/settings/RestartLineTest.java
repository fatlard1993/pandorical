package justfatlard.pandorical.settings;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RestartLineTest {
	@Test
	void aServerSettingWaitsForTheServerToRestart() {
		assertEquals("takes effect when the server restarts.", SettingsRegistry.restartLine(SettingsRegistry.Kind.SERVER, true));
	}

	@Test
	void inAWorldOfYourOwnItWaitsForTheWorldToBeOpenedAgain() {
		assertEquals("takes effect when you next open this world.", SettingsRegistry.restartLine(SettingsRegistry.Kind.SERVER, false));
	}

	@Test
	void aClientSettingWaitsForTheGameWherever() {
		assertEquals("takes effect when you restart your game.", SettingsRegistry.restartLine(SettingsRegistry.Kind.CLIENT, true));
		assertEquals("takes effect when you restart your game.", SettingsRegistry.restartLine(SettingsRegistry.Kind.CLIENT, false));
	}
}
