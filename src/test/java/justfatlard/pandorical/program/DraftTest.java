package justfatlard.pandorical.program;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DraftTest {

	@Test
	void linesComeApartIntoFieldsAndGoBackTogether() {
		Draft draft = new Draft("take #logs from nearest chest\nwalk to 1 2 3\nwhen powered 4 5 6\nwait 20\nsort\n");
		assertEquals(new Draft.Shape("take", List.of("from"), List.of("#logs", "nearest chest")), Draft.shape(draft.lines().get(0)));
		draft.setField(0, 0, "cobblestone");
		draft.setField(0, 1, "7 8 9");
		draft.setField(1, 0, "nearest lodestone");
		draft.setField(2, 0, "nearest lever");
		draft.setField(3, 0, "40");
		assertEquals("take cobblestone from 7 8 9\nwalk to nearest lodestone\nwhen powered nearest lever\nwait 40\nsort\n", draft.text());
		assertEquals(Set.of(), draft.badLines());
	}

	@Test
	void aHalfTypedLineStaysAsTypedAndIsMarked() {
		Draft draft = new Draft("put any into\nsort\ndance");
		assertEquals(new Draft.Shape("put", List.of("into"), List.of("any", "")), Draft.shape("put any into"));
		assertNull(Draft.shape("dance"));
		assertEquals(Set.of(0, 2), draft.badLines());
		assertEquals("put any into\nsort\ndance\n", draft.text());
	}

	@Test
	void aClickNeedsNoItem() {
		assertEquals(new Draft.Shape("on click", List.of("with"), List.of("emerald")), Draft.shape("on click with emerald"));
		assertEquals(new Draft.Shape("on click", List.of("with"), List.of("")), Draft.shape("on click"));
		assertEquals(new Draft.Shape("ask", List.of(), List.of("Shall We?")), Draft.shape("ask Shall We?"));
		Draft draft = new Draft("on click with emerald\nend");
		draft.setField(0, 0, "");
		assertEquals("on click\nend\n", draft.text());
		draft.setField(0, 0, "#logs");
		assertEquals("on click with #logs\nend\n", draft.text());
		Draft asked = new Draft("on click\nask Well?\nchoice Yes\nsay Good\nchoice No\nend\nend\nwait 1");
		assertEquals(List.of(0, 1, 1, 2, 1, 1, 0, 0), asked.depths());
	}

	@Test
	void aHornNeedsNoCall() {
		assertEquals(new Draft.Shape("on horn", List.of(), List.of("ponder")), Draft.shape("on horn ponder"));
		assertEquals(new Draft.Shape("on horn", List.of(), List.of("")), Draft.shape("on horn"));
		Draft draft = new Draft("on horn ponder\nwait 1\nend\nwait 1");
		draft.setField(0, 0, "");
		assertEquals("on horn\nwait 1\nend\nwait 1\n", draft.text());
		draft.setField(0, 0, "sing");
		assertEquals("on horn sing\nwait 1\nend\nwait 1\n", draft.text());
		assertEquals(List.of(0, 1, 0, 0), draft.depths());
	}

	@Test
	void whereToSailKeepsItsCase() {
		assertEquals(new Draft.Shape("sail", List.of("to"), List.of("Harbour Town")), Draft.shape("sail to Harbour Town"));
		Draft draft = new Draft("sail to Harbour Town");
		draft.setField(0, 0, "Old Lighthouse");
		assertEquals("sail to Old Lighthouse\n", draft.text());
	}

	@Test
	void linesMoveAndGo() {
		Draft draft = new Draft("wait 1\nwait 2\nwait 3");
		draft.move(2, -1);
		draft.move(0, -1);
		draft.remove(0);
		assertEquals(List.of("wait 3", "wait 2"), draft.lines());
	}

	@Test
	void everyFreshLineParses() {
		for (String verb : Draft.VERBS) {
			// In the company the screen gives it: a repeat or an if comes with its end, an else and an end sit inside one.
			String fresh = Draft.fresh(verb, "1 2 3");
			String text = switch (verb) {
				case "repeat", "if", "ask", "show", "on click", "on horn" -> fresh + "\nend";
				case "else" -> "if holding any\n" + fresh + "\nend";
				case "choice" -> "ask Well?\n" + fresh + "\nend";
				case "end" -> "repeat 2\n" + fresh;
				default -> fresh;
			};
			assertEquals(Set.of(), new Draft(text).badLines(), verb);
		}
	}

	@Test
	void linesInsideRepeatsAndIfsAreDeeper() {
		Draft draft = new Draft("repeat 2\nif holding any\nsort\nelse\nwait 5\nend\nend\nsort");
		assertEquals(List.of(0, 1, 2, 1, 2, 1, 0, 0), draft.depths());
	}

	@Test
	void aProgramCopiedOutPastesBackIntoOneLine() {
		String text = "repeat 2\n  take any from 1 2 3\n  put any into nearest chest\nend\n";
		String line = Draft.oneLine(text);
		assertEquals("repeat 2; take any from 1 2 3; put any into nearest chest; end", line);
		Draft pasted = new Draft("wait 20\n");
		pasted.add("");
		pasted.set(1, line);
		assertEquals("wait 20\nrepeat 2\ntake any from 1 2 3\nput any into nearest chest\nend\n", pasted.text());
		assertTrue(pasted.parse().ok());
		assertEquals(new Draft(text).text(), new Draft(line).text());
	}

	@Test
	void pickUpsPlaceEmptiedLeavesNoNear() {
		Draft draft = new Draft("pick up #wool near nearest grass_block\npick up #logs");
		assertEquals(List.of("#logs", ""), Draft.shape(draft.lines().get(1)).fields());
		draft.setField(0, 1, "");
		assertEquals("pick up #wool", draft.lines().get(0));
		draft.setField(1, 1, "nearest chest");
		assertEquals("pick up #logs near nearest chest", draft.lines().get(1));
		assertTrue(draft.parse().ok());
	}
}
