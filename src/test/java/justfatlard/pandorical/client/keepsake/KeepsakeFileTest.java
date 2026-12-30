package justfatlard.pandorical.client.keepsake;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;

class KeepsakeFileTest {
	private static final String SERVER = "01234567-89ab-cdef-0123-456789abcdef";

	@TempDir
	Path folder;

	private KeepsakeFile of(String account) {
		return new KeepsakeFile(folder, SERVER, "play.example:25565", account);
	}

	@Test
	void switchingAccountsAndBackKeepsEachOnesPass() {
		of("Alice").write(Map.of("pass", "a"));
		of("Bob").write(Map.of("pass", "b"));
		assertEquals(Map.of("pass", "a"), of("Alice").read());
		assertEquals(Map.of("pass", "b"), of("Bob").read());
	}

	@Test
	void aSecondAccountStartsWithNothing() {
		of("Alice").write(Map.of("pass", "a"));
		assertEquals(Map.of(), of("Bob").read());
	}

	@Test
	void aFileFromBeforeAccountsIsOfferedUntilTheAccountHasItsOwn() throws Exception {
		of("Alice").write(Map.of("pass", "old"));
		try (Stream<Path> files = Files.list(folder)) {
			Path own = files.findFirst().orElseThrow();
			Files.move(own, folder.resolve(own.getFileName().toString().replaceFirst("@[0-9a-f]+\\.json$", ".json")));
		}
		of("Bob").write(Map.of("pass", "b"));
		assertEquals(Map.of("pass", "old"), of("Alice").read());
		assertEquals(Map.of("pass", "b"), of("Bob").read());
	}

	@Test
	void anIdNotShapedLikeAServersReachesNoFile() {
		KeepsakeFile odd = new KeepsakeFile(folder, "../../x", "a", "Alice");
		odd.write(Map.of("pass", "a"));
		assertEquals(Map.of(), odd.read());
	}
}
