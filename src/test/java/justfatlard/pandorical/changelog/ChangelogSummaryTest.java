package justfatlard.pandorical.changelog;

import justfatlard.pandorical.house.House;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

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

	private static Changelog.Change updated(String name, String... lines) {
		return new Changelog.Change(Changelog.Kind.UPDATED, name, name, "1.0.0", "1.0.1", List.of(lines));
	}

	@Test
	void anUpdateWithNothingToTellIsNotCounted() {
		assertEquals("1 updated since you were last here",
			Changelog.summaryOf(List.of(updated("A", "Doors swing together."), updated("B"), updated("C"))));
	}

	@Test
	void updatesWithNothingToTellAreNoReasonToOffer() {
		assertNull(Changelog.summaryOf(List.of(updated("A"), updated("B"))));
	}
}
