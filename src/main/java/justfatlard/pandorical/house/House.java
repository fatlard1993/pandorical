package justfatlard.pandorical.house;

import justfatlard.pandorical.Pandorical;
import justfatlard.pandorical.settings.ModCatalog;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import org.jspecify.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.NavigableMap;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What this server says in its own voice, from the {@code README.md} in its game directory: the readme of the pack it
 * runs, which ender lays there, or one an operator writes.
 *
 * <p>Every other word a player reads on arrival is a mod's, written once for every server that runs it. Some things
 * only this server knows: what kind of place it is, where its web map lives, that it moved to a new Minecraft last
 * week. Without a place of their own they end up said a hundred times over in every mod's notes, or not at all.
 *
 * <pre>{@code
 * # The house
 *
 * Nothing here punishes you for playing.
 *
 * ## News
 *
 * - 2026-12-09: We moved to Minecraft 26.4.
 *
 * ## For server owners
 *
 * How to import the pack, which players never see.
 * }</pre>
 *
 * <p>Only what a player is shown of a mod's readme counts here too: everything above its {@code For server owners} or
 * {@code Setting it up} section. Its title is the server's name, and the rest heads the brief. A {@code News} section's
 * items, each starting with its date year first, are shown to a returning player who has not seen them yet, ahead of
 * every mod's notes.
 *
 * <p>Read when the server starts, so an edit takes effect at the next restart. No readme is a server with nothing to
 * add, and one that will not read is logged and treated the same.
 */
public final class House {
	private House() {}

	/** What a server is called when its readme gives it no title. */
	public static final String DEFAULT_NAME = "This server";

	/** The section of dated news. */
	static final String NEWS_HEADING = "News";

	private static final Pattern DATED = Pattern.compile("^(\\d{4}-\\d{2}-\\d{2})[:,]?\\s+(.+)$");

	/** {@code undated} is the news items that gave no date, and so are said nowhere. */
	public record Data(String name, List<String> overview, NavigableMap<String, List<String>> notes, List<String> undated) {
		static final Data EMPTY = new Data(DEFAULT_NAME, List.of(), Collections.emptyNavigableMap(), List.of());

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
		return FabricLoader.getInstance().getGameDir().resolve("README.md");
	}

	private static Data read() {
		Path file = file();
		if (!Files.isRegularFile(file)) return Data.EMPTY;
		try {
			Data parsed = parse(Files.readString(file, StandardCharsets.UTF_8));
			for (String line : parsed.undated())
				Pandorical.LOGGER.warn("[pandorical] {} has news with no date, so no player is shown it: {}", file, line);
			return parsed;
		} catch (Exception e) {
			Pandorical.LOGGER.warn("[pandorical] could not read {}: {}", file, e.toString());
			return Data.EMPTY;
		}
	}

	static Data parse(String markdown) {
		String name = "";
		List<String> overview = new ArrayList<>();
		NavigableMap<String, List<String>> notes = new TreeMap<>();
		List<String> undated = new ArrayList<>();
		boolean news = false;
		for (ModCatalog.Line line : ModCatalog.forPlayers(ModCatalog.flatten(markdown))) {
			String text = line.text().strip();
			if (line.kind() == ModCatalog.Kind.HEADING) {
				if (line.level() == 1 && name.isEmpty()) name = text;
				else news = line.level() <= 2 && text.equalsIgnoreCase(NEWS_HEADING);
				continue;
			}
			if (text.isEmpty() || line.kind() == ModCatalog.Kind.RULE) continue;
			if (!news) {
				overview.add(text);
				continue;
			}
			Matcher dated = DATED.matcher(text);
			if (dated.matches()) notes.computeIfAbsent(dated.group(1), date -> new ArrayList<>()).add(dated.group(2).strip());
			else undated.add(text);
		}
		notes.replaceAll((date, lines) -> List.copyOf(lines));
		return new Data(name.isEmpty() ? DEFAULT_NAME : name, List.copyOf(overview),
			Collections.unmodifiableNavigableMap(notes), List.copyOf(undated));
	}
}
