package justfatlard.pandorical.brief;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BriefGroupsTest {
	private static Brief.Entry entry(String id, String group) {
		return new Brief.Entry(id, id, List.of("line"), group);
	}

	@Test
	void namedGroupsComeFirstThenMoreThenTheHood() {
		List<Brief.Entry> arranged = Brief.arranged(List.of(
			entry("lithium", Brief.UNDER_THE_HOOD),
			entry("stackz", Brief.MORE),
			entry("cobble-jaws", "Creatures"),
			entry("moredoor", "Building"),
			entry("beets-bears", "creatures")));
		assertEquals(List.of("moredoor", "cobble-jaws", "beets-bears", "stackz", "lithium"),
			arranged.stream().map(Brief.Entry::modId).toList());
	}

	@Test
	void aGroupKeepsTheOrderItsModsCameIn() {
		List<Brief.Entry> arranged = Brief.arranged(List.of(
			entry("beets-bears", "Creatures"), entry("amethyst-door", "Building"), entry("cobble-jaws", "Creatures")));
		assertEquals(List.of("amethyst-door", "beets-bears", "cobble-jaws"),
			arranged.stream().map(Brief.Entry::modId).toList());
	}
}
