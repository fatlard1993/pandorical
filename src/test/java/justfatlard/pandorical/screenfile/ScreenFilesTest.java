package justfatlard.pandorical.screenfile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import java.util.Set;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

class ScreenFilesTest {

	private static ScreenFiles.Written read(String json) {
		return ScreenFiles.parse(JsonParser.parseString(json).getAsJsonObject());
	}

	@Test
	void aScreenFileReads() {
		ScreenFiles.Written screen = read("""
			{"title": "The Forge", "width": 200, "height": 110, "components": [
			  {"id": "bg", "type": "panel", "x": 0, "y": 0, "w": 200, "h": 110, "props": {"border": "beveled"}, "children": [
			    {"id": "hello", "type": "text", "x": 10, "y": 10, "props": {"text": "Welcome, {clicker}. {worker} can mend that.", "max_lines": 2}}
			  ]},
			  {"id": "mend", "type": "button", "x": 10, "y": 80, "w": 85, "h": 20, "props": {"label": "Mend it"}}
			]}""");
		assertEquals(200, screen.width());
		assertEquals("The Forge", screen.title());
		assertEquals(Set.of("mend"), screen.buttons());
		assertEquals("2", screen.components().get(0).children().get(0).props().get("max_lines"));
		var filled = ScreenFiles.fill(screen.components(), Map.of("clicker", "Alex", "worker", "Smith"));
		assertEquals("Welcome, Alex. Smith can mend that.", filled.get(0).children().get(0).props().get("text"));
	}

	@Test
	void whatIsWrongIsSaid() {
		assertTrue(assertThrows(IllegalArgumentException.class, () -> read("{\"width\": 100}")).getMessage().contains("components"));
		assertTrue(assertThrows(IllegalArgumentException.class, () -> read("""
			{"components": [{"id": "a", "type": "button"}, {"id": "a", "type": "text"}]}""")).getMessage().contains("two components"));
		assertTrue(assertThrows(IllegalArgumentException.class, () -> read("""
			{"components": [{"id": "slots", "type": "inventory_grid"}]}""")).getMessage().contains("not one a data screen holds"));
		assertTrue(assertThrows(IllegalArgumentException.class, () -> read("""
			{"width": 5000, "components": []}""")).getMessage().contains("width"));
	}
}
