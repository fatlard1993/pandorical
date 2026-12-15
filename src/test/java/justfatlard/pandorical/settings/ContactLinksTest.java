package justfatlard.pandorical.settings;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ContactLinksTest {
	private static final String REPO = "https://github.com/someone/some-mod";

	@Test
	void aHomepageThatIsTheRepositoryIsCalledSource() {
		Map<String, String> links = ModCatalog.contactLinks(REPO, REPO + "/issues", REPO);
		assertEquals(List.of("Source", "Issues"), List.copyOf(links.values()));
	}

	@Test
	void aHomepageOfItsOwnKeepsItsName() {
		Map<String, String> links = ModCatalog.contactLinks("https://some-mod.example", null, REPO);
		assertEquals(List.of("Source", "Homepage"), List.copyOf(links.values()));
	}
}
