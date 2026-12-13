package justfatlard.pandorical.api.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A config file holds only what an op chose: a setting left at its default follows the mod's
 * default when that changes, and a value a file was written with by an older default reads as the
 * new one.
 */
class ConfigFileTest {
	static final class Strike {
		@Entry(was = "8")
		int blocks = 4;
		@Entry(was = "0.2")
		double odds = 0.1;
		boolean on = true;
	}

	@TempDir
	Path dir;

	@Test
	void anOldDefaultWrittenWholeReadsAsTheNewOne() throws IOException {
		Path path = dir.resolve("strike.json");
		Files.writeString(path, "{\"blocks\": 8, \"odds\": 0.2, \"on\": true}");
		Strike read = ConfigFile.open(path, Strike.class).get();
		assertEquals(4, read.blocks, "a file written with the old default of 8 keeps it");
		assertEquals(0.1, read.odds, "a file written with the old default of 0.2 keeps it");
		assertTrue(read.on);
	}

	@Test
	void aChoiceIsKept() throws IOException {
		Path path = dir.resolve("strike.json");
		Files.writeString(path, "{\"blocks\": 9, \"on\": false}");
		Strike read = ConfigFile.open(path, Strike.class).get();
		assertEquals(9, read.blocks);
		assertFalse(read.on);
		String written = Files.readString(path);
		assertTrue(written.contains("\"blocks\": 9") && written.contains("\"on\": false"), "a choice was not written back: " + written);
	}

	@Test
	void aDefaultIsNotWrittenDown() throws IOException {
		Path path = dir.resolve("strike.json");
		ConfigFile<Strike> file = ConfigFile.open(path, Strike.class);
		file.get().odds = 0.3;
		file.save();
		String written = Files.readString(path);
		assertFalse(written.contains("blocks") || written.contains("\"on\""), "defaults were written down, so a new default never reaches this file: " + written);
		assertTrue(written.contains("\"odds\": 0.3"), "the one change was not written: " + written);
	}

	@Test
	void anOldWholeFileKeepsItsOneChoiceThroughARewrite() throws IOException {
		Path path = dir.resolve("strike.json");
		Files.writeString(path, "{\"blocks\": 8, \"odds\": 0.25, \"on\": true}");
		ConfigFile<Strike> file = ConfigFile.open(path, Strike.class);
		file.save();
		Strike again = ConfigFile.open(path, Strike.class).get();
		assertEquals(4, again.blocks);
		assertEquals(0.25, again.odds, "the one value an op chose was lost on rewrite");
		assertTrue(again.on);
	}

	@Test
	void aChoiceNoDefaultEverHadIsNeverTouched() throws IOException {
		Path path = dir.resolve("strike.json");
		Files.writeString(path, "{\"blocks\": 7, \"odds\": 0.05}");
		Strike read = ConfigFile.open(path, Strike.class).get();
		assertEquals(7, read.blocks);
		assertEquals(0.05, read.odds);
	}

	@Test
	void aFieldWithNoPastDefaultsKeepsWhatItHolds() throws IOException {
		Path path = dir.resolve("strike.json");
		Files.writeString(path, "{\"on\": true}");
		ConfigFile<Strike> file = ConfigFile.open(path, Strike.class);
		assertTrue(file.get().on);
		file.get().on = false;
		file.save();
		assertFalse(ConfigFile.open(path, Strike.class).get().on, "turned off and saved, it read back on");
	}

	@Test
	void aFieldTheModNoLongerHasIsDroppedAndTheRestRead() throws IOException {
		Path path = dir.resolve("strike.json");
		Files.writeString(path, "{\"blocks\": 6, \"gone\": 3}");
		ConfigFile<Strike> file = ConfigFile.open(path, Strike.class);
		assertEquals(6, file.get().blocks);
		assertEquals(0.1, file.get().odds);
		assertFalse(Files.readString(path).contains("gone"));
	}
}
