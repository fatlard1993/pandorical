package justfatlard.pandorical.changelog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import justfatlard.pandorical.api.ComponentType;
import justfatlard.pandorical.protocol.ComponentDef;
import org.junit.jupiter.api.Test;

class WhatsNewScreenTest {

	private static Changelog.Change updated(String name, String... lines) {
		return new Changelog.Change(Changelog.Kind.UPDATED, name, name, "1.0.0", "1.0.1", List.of(lines));
	}

	@Test
	void updatesWithNothingToTellFoldIntoOneLineAfterTheRest() {
		List<Changelog.Change> changes = List.of(updated("A", "Doors swing together."), updated("B"), updated("C"), updated("D"));
		var rows = WhatsNewScreen.rows(changes, true, 284);
		assertEquals(3, rows.size());
		assertEquals("And 3 more updated, with nothing you would notice.", ((WhatsNewScreen.Quiet) rows.get(2)).text());
	}

	@Test
	void whenNoUpdateHasAnythingToTellTheLineSaysSoAlone() {
		var rows = WhatsNewScreen.rows(List.of(updated("B"), updated("C")), true, 284);
		assertEquals(2, rows.size());
		assertEquals("2 mods updated, with nothing you would notice.", ((WhatsNewScreen.Quiet) rows.get(1)).text());
		assertEquals("One mod updated, with nothing you would notice.", WhatsNewScreen.quiet(List.of(updated("B"))));
	}

	@Test
	void aModAskedForWithNothingNewSaysOnlyTheVersionItsNotesBelongTo() {
		var latest = new Changelog.Change(Changelog.Kind.UPDATED, "mod", "Mod", null, "1.3.2", List.of("A note"));
		assertEquals("1.3.2", latest.versions());
		var moved = new Changelog.Change(Changelog.Kind.UPDATED, "mod", "Mod", "1.3.1", "1.3.2", List.of());
		assertEquals("1.3.1 to 1.3.2", moved.versions());
	}

	/** A day the whole suite released: every mod moved on, each with a few notes. */
	private static List<Changelog.Change> releaseDay(int mods, int notes) {
		List<Changelog.Change> changes = new ArrayList<>();
		for (int i = 0; i < mods; i++) {
			changes.add(new Changelog.Change(Changelog.Kind.UPDATED, "mod" + i, "Mod " + i, "1.0." + i, "1.0." + (i + 1),
				Collections.nCopies(notes, "A note about what changed")));
		}
		return changes;
	}

	private static int lines(List<ComponentDef> defs) {
		int n = 0;
		for (ComponentDef def : defs) n += def.children().isEmpty() ? 1 : lines(def.children());
		return n;
	}

	@Test
	void aWholeSuiteReleasingFitsWhatAClientTakes() {
		List<ComponentDef> body = WhatsNewScreen.body(WhatsNewScreen.rows(releaseDay(150, 6), true, 284), 284);
		ComponentDef list = new ComponentDef("changes", ComponentType.SCROLL_PANEL, 0, 0, 284, 168, Map.of(), body);

		assertTrue(lines(body) > 1024, "the release day drawn has more lines than a client takes in one list");
		assertNull(ComponentDef.refusal(list));
	}
}
