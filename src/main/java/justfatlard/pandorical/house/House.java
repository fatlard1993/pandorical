package justfatlard.pandorical.house;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import justfatlard.pandorical.Pandorical;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import org.jspecify.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;
import java.util.function.Predicate;

/**
 * What this server says in its own voice, from {@code config/pandorical/house.json}.
 *
 * <p>Every other word a player reads on arrival is a mod's, written once for every server that runs
 * it. Some things only this server knows: what kind of place it is, where its web map lives, who to
 * ask for a password, that it moved to a new Minecraft last week. Without a place of their own they
 * end up said a hundred times over in every mod's notes, or not at all.
 *
 * <pre>{@code
 * {
 *   "name": "The house",
 *   "overview": ["Nothing here punishes you for playing."],
 *   "notes": { "2026-12-01": ["We moved to Minecraft 26.4."] },
 *   "mods": { "web-map-justfatlard": ["The map is at map.example.net."] },
 *   "groups": { "voicechat": "Together" }
 * }
 * }</pre>
 *
 * <p>The overview heads the brief. Notes are keyed by date, written year first so they sort as
 * written, and a returning player is shown the ones dated after their last visit, ahead of every
 * mod's. A mod's lines are said under its own overview in the brief, and a group files a mod under
 * a heading of the house's choosing, over whatever the mod chose. Both are keyed by mod id, which is
 * not always the name a mod goes by, so a key naming no loaded mod is logged at start.
 *
 * <p>Read when the server starts, so an edit takes effect at the next restart. No file is a server
 * with nothing to add, and a file that will not read is logged and treated the same.
 */
public final class House {
	private House() {}

	/** What a server is called when its file gives it no name. */
	public static final String DEFAULT_NAME = "This server";

	public record Data(String name, List<String> overview, NavigableMap<String, List<String>> notes,
			Map<String, List<String>> mods, Map<String, String> groups) {
		static final Data EMPTY = new Data(DEFAULT_NAME, List.of(), Collections.emptyNavigableMap(), Map.of(), Map.of());

		/** The newest note's date, or null with none. */
		public @Nullable String latest() {
			return notes.isEmpty() ? null : notes.lastKey();
		}

		/** Every note dated after this one, oldest first; all of them after null. */
		public List<String> notesAfter(@Nullable String seen) {
			List<String> out = new ArrayList<>();
			for (List<String> lines : (seen == null ? notes : notes.tailMap(seen, false)).values()) out.addAll(lines);
			return out;
		}
	}

	private static volatile @Nullable Data data;

	public static Data get() {
		Data now = data;
		if (now == null) {
			now = read();
			data = now;
		}
		return now;
	}

	/** Wired once, from Pandorical's own init. */
	public static void register() {
		ServerLifecycleEvents.SERVER_STARTING.register(server -> data = read());
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("pandorical").resolve("house.json");
	}

	private static Data read() {
		Path file = file();
		if (!Files.isRegularFile(file)) return Data.EMPTY;
		try {
			Data parsed = parse(Files.readString(file, StandardCharsets.UTF_8));
			for (String id : strays(parsed, FabricLoader.getInstance()::isModLoaded))
				Pandorical.LOGGER.warn("[pandorical] {} names {}, which is no loaded mod's id, so what it says of it is said nowhere", file, id);
			return parsed;
		} catch (Exception e) {
			Pandorical.LOGGER.warn("[pandorical] could not read {}: {}", file, e.toString());
			return Data.EMPTY;
		}
	}

	static Data parse(String text) {
		JsonObject json = JsonParser.parseString(text).getAsJsonObject();
		String name = json.has("name") && json.get("name").isJsonPrimitive() ? json.get("name").getAsString().strip() : "";

		NavigableMap<String, List<String>> notes = new TreeMap<>();
		if (json.has("notes") && json.get("notes").isJsonObject()) {
			for (var entry : json.getAsJsonObject("notes").entrySet()) {
				List<String> lines = lines(entry.getValue());
				if (!lines.isEmpty()) notes.put(entry.getKey().strip(), lines);
			}
		}

		Map<String, List<String>> mods = new LinkedHashMap<>();
		if (json.has("mods") && json.get("mods").isJsonObject()) {
			for (var entry : json.getAsJsonObject("mods").entrySet()) {
				List<String> lines = lines(entry.getValue());
				if (!lines.isEmpty()) mods.put(entry.getKey().strip(), lines);
			}
		}

		Map<String, String> groups = new LinkedHashMap<>();
		if (json.has("groups") && json.get("groups").isJsonObject()) {
			for (var entry : json.getAsJsonObject("groups").entrySet()) {
				if (!entry.getValue().isJsonPrimitive()) continue;
				String group = entry.getValue().getAsString().strip();
				if (!group.isEmpty()) groups.put(entry.getKey().strip(), group);
			}
		}

		return new Data(name.isEmpty() ? DEFAULT_NAME : name, lines(json.get("overview")),
			Collections.unmodifiableNavigableMap(notes), Map.copyOf(mods), Map.copyOf(groups));
	}

	/** The keys under mods and groups that name no mod this game has loaded. */
	static List<String> strays(Data house, Predicate<String> loaded) {
		return java.util.stream.Stream.concat(house.mods().keySet().stream(), house.groups().keySet().stream())
			.distinct().filter(id -> !loaded.test(id)).sorted().toList();
	}

	/** One string, or an array of them, as the mods' own files take them. */
	private static List<String> lines(@Nullable JsonElement element) {
		List<String> out = new ArrayList<>();
		if (element == null || element.isJsonNull()) return out;
		if (element.isJsonArray()) {
			for (JsonElement each : element.getAsJsonArray()) {
				if (each.isJsonPrimitive() && !each.getAsString().isBlank()) out.add(each.getAsString().strip());
			}
		} else if (element.isJsonPrimitive() && !element.getAsString().isBlank()) {
			out.add(element.getAsString().strip());
		}
		return List.copyOf(out);
	}
}
