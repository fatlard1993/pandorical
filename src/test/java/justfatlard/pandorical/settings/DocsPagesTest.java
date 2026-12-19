package justfatlard.pandorical.settings;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class DocsPagesTest {
	private static final String README = """
		# Kitchen

		![A pie](screenshots/pie.jpg)

		Smoked meat, cheese and pies.

		## Pictures

		<img src="x.png">

		## Learn more

		- [The cellar](docs/cellar.md): cheese and drinks, read through [Block Tip](https://github.com/x/block-tip).
		- [Meat](docs/meat.md#cuts) and [Smoking](./docs/smoking.md).
		- [Gone](docs/gone.md): a page the jar does not carry.

		## For server owners

		Installing is in [DEVELOPMENT.md](DEVELOPMENT.md).
		""";

	private static Map<String, String> pages() {
		Map<String, String> pages = new LinkedHashMap<>();
		pages.put("smoking.md", "# Smoking\n\nWood only. Back to [the readme](../README.md).\n");
		pages.put("cellar.md", "# The cellar\n\n| Drink | Days |\n|---|---|\n| [Mead](meat.md) | 3 |\n\nSee [Smoking](smoking.md#woods).\n");
		pages.put("meat.md", "Cuts by animal.\n");
		pages.put("zebra.md", "# Zebra\n\nNothing links here.\n");
		return pages;
	}

	private static int lineOf(List<ModCatalog.Line> lines, String start) {
		for (int i = 0; i < lines.size(); i++) {
			if (lines.get(i).text().startsWith(start)) return i;
		}
		throw new AssertionError("no line starting " + start + " in " + lines);
	}

	@Test
	void eachReadmeLineLinksThePagesItsOwnTextLinks() {
		ModCatalog.Docs docs = ModCatalog.docsOf(README, pages());
		List<ModCatalog.Line> readme = ModCatalog.flatten(README);
		assertEquals(List.of("cellar.md"), docs.readmeLinks().get(lineOf(readme, "The cellar: cheese")));
		assertEquals(List.of("meat.md", "smoking.md"), docs.readmeLinks().get(lineOf(readme, "Meat and Smoking")));
		assertNull(docs.readmeLinks().get(lineOf(readme, "Gone")), "a page the jar does not carry was linked");
		assertNull(docs.readmeLinks().get(lineOf(readme, "Installing")), "a file outside docs/ was linked");
		assertEquals(2, docs.readmeLinks().size(), "a line that links no page was counted: " + docs.readmeLinks());
	}

	@Test
	void pagesComeInTheOrderTheReadmeLinksThemThenByName() {
		ModCatalog.Docs docs = ModCatalog.docsOf(README, pages());
		assertEquals(List.of("cellar.md", "meat.md", "smoking.md", "zebra.md"),
			docs.pages().stream().map(ModCatalog.Page::file).toList());
	}

	@Test
	void aPageIsTitledByItsHeadingOrElseItsFile() {
		ModCatalog.Docs docs = ModCatalog.docsOf(README, pages());
		assertEquals("The cellar", docs.page("cellar.md").title());
		assertEquals("meat", docs.page("meat.md").title());
	}

	@Test
	void aPageLinksItsNeighboursAndTheReadmeBack() {
		ModCatalog.Docs docs = ModCatalog.docsOf(README, pages());
		ModCatalog.Page cellar = docs.page("cellar.md");
		assertEquals(List.of("meat.md"), cellar.links().get(lineOf(cellar.lines(), "Mead")));
		assertEquals(List.of("smoking.md"), cellar.links().get(lineOf(cellar.lines(), "See Smoking")));
		ModCatalog.Page smoking = docs.page("smoking.md");
		assertEquals(List.of(ModCatalog.FRONT_PAGE), smoking.links().get(lineOf(smoking.lines(), "Wood only")));
	}

	@Test
	void aLinkResolvesOnlyToAPageTheJarCarries() {
		Set<String> files = Set.of("a.md");
		assertEquals("a.md", ModCatalog.pageOf("", "docs/a.md", files));
		assertEquals("a.md", ModCatalog.pageOf("docs/", "./a.md#top", files));
		assertEquals(ModCatalog.FRONT_PAGE, ModCatalog.pageOf("docs/", "../README.md", files));
		assertNull(ModCatalog.pageOf("", "docs/b.md", files));
		assertNull(ModCatalog.pageOf("", "https://example.com/docs/a.md", files));
		assertNull(ModCatalog.pageOf("", "../docs/a.md", files));
		assertNull(ModCatalog.pageOf("docs/", "../../docs/a.md", files));
		assertNull(ModCatalog.pageOf("", "/docs/a.md", files));
	}

	@Test
	void readingLinksLeavesTheTextAsItWas() {
		assertEquals(List.of("Kitchen", "Smoked meat, cheese and pies.", "Learn more",
				"The cellar: cheese and drinks, read through Block Tip.", "Meat and Smoking.",
				"Gone: a page the jar does not carry.", "For server owners", "Installing is in DEVELOPMENT.md."),
			ModCatalog.flatten(README).stream().map(ModCatalog.Line::text).toList());
	}

	@Test
	void eachOpenButtonNamesItsPage() {
		assertEquals("cellar.md", SettingsRegistry.pageNamed("doc:cellar.md"));
		assertEquals("cellar.md", SettingsRegistry.pageNamed("doc:cellar.md~3"));
		assertEquals(ModCatalog.FRONT_PAGE, SettingsRegistry.pageNamed("doc:"));
		assertEquals(ModCatalog.FRONT_PAGE, SettingsRegistry.pageNamed("doc:~2"));
	}
}
