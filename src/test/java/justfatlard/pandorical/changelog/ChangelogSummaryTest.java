package justfatlard.pandorical.changelog;

import justfatlard.pandorical.house.House;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ChangelogSummaryTest {
	@Test
	void houseNewsLeadsTheNotice() {
		assertEquals("news from the cabin, 2 updated since you were last here", Changelog.summary("the cabin", 0, 2, 0));
	}

	@Test
	void anUnnamedHouseIsThisServer() {
		assertEquals("news from this server since you were last here", Changelog.summary(House.DEFAULT_NAME, 0, 0, 0));
	}

	@Test
	void withoutNewsItIsTheModsAlone() {
		assertEquals("1 new mod since you were last here", Changelog.summary(null, 1, 0, 0));
	}
}
