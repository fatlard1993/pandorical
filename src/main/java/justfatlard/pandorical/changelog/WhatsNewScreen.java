package justfatlard.pandorical.changelog;

import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.ScreenApi;
import justfatlard.pandorical.settings.Glyphs;
import justfatlard.pandorical.api.ScreenBuilder;
import justfatlard.pandorical.form.SimpleForm;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * What changed while you were away, grouped into what arrived, what moved on and what is gone.
 *
 * <p>Its own screen rather than the mods screen with marks on it: the mods screen answers "what is
 * running here", and this answers "what is different", which is a list that exists for one reading
 * and then never again. Marking up the other one would leave every later visit carrying badges
 * about a visit already finished.
 *
 * <p>What a mod says about itself is shown under its name. A mod with nothing to say is still
 * listed, by the versions it moved between, so a change nobody wrote up is still a change the
 * player is told about.
 */
final class WhatsNewScreen {
	private WhatsNewScreen() {}

	private static final String TYPE = "pandorical:whats_new_screen";

	private static final int WIDTH = 300;
	private static final int HEIGHT = 200;
	private static final int PAD = 8;
	private static final int LINE = 10;
	private static final int ROW = 14;
	private static final int ICON = 16;
	/** Space under a mod's last note before the next mod's name. */
	private static final int ENTRY_GAP = 8;
	/** Space over a section heading, and between it and the first mod under it. */
	private static final int HEADING_ABOVE = 10;
	private static final int HEADING_BELOW = 4;
	/** How far a note is indented under its mod name. */
	private static final int NOTE_INSET = 6;

	// Eight digits, alpha first, like every other colour here. And on a dark frame, because the
	// notes were light grey on the light grey a bare panel draws: the headings and the version
	// numbers were tinted enough to read, and the actual words of what changed were grey on grey.
	// A "what's new" screen nobody can read the "what" of is the same as not writing one.
	private static final String FRAME_BACKGROUND = "#F0101010";
	private static final String FRAME_BORDER = "#FF4A4A4A";
	private static final String HEADING_COLOR = "#FFFFD8A0";
	private static final String NOTE_COLOR = "#FFD8D8D8";
	private static final String VERSION_COLOR = "#FF80B8FF";

	static void register() {
		PandoricalApi.screens().onActionFallback(TYPE, (player, data) -> {
			if ("done".equals(data.get(ScreenApi.FALLBACK_COMPONENT_ID_KEY))) {
				PandoricalApi.screens().close(player, TYPE);
			}
		});
	}

	/** The same, as a form, for a client that can't draw Pandorical's screens. */
	static void openForm(ServerPlayer player) {
		List<Changelog.Change> changes = Changelog.INSTANCE.pendingFor(player);
		boolean since = !changes.isEmpty();
		if (!since) changes = Changelog.INSTANCE.latest();
		var form = SimpleForm.titled(since ? "Since you were away" : "What's new");
		if (since) {
			section(form, changes, Changelog.Kind.HOUSE, "From the house");
			section(form, changes, Changelog.Kind.ADDED, "New here");
			section(form, changes, Changelog.Kind.UPDATED, "Changed");
			section(form, changes, Changelog.Kind.REMOVED, "No longer here");
		} else {
			section(form, changes, Changelog.Kind.HOUSE, "From the house");
			section(form, changes, Changelog.Kind.UPDATED, "The latest from each mod");
		}
		if (changes.isEmpty()) form.text("Nothing to report.");
		form.open(player);
	}

	private static void section(SimpleForm form, List<Changelog.Change> changes, Changelog.Kind kind, String heading) {
		StringBuilder text = new StringBuilder();
		for (Changelog.Change change : changes) {
			if (change.kind() != kind || isQuiet(change)) continue;
			String versions = change.versions();
			text.append('\n').append(change.name()).append(" (").append(versions).append(')');
			for (String line : change.lines()) text.append("\n  - ").append(line);
		}
		String quiet = kind == Changelog.Kind.UPDATED ? quiet(changes) : null;
		if (quiet != null) text.append('\n').append(quiet);
		if (!text.isEmpty()) form.text(heading + text);
	}

	static void open(ServerPlayer player) {
		List<Changelog.Change> changes = Changelog.INSTANCE.pendingFor(player);
		boolean since = !changes.isEmpty();
		if (!since) changes = Changelog.INSTANCE.latest();

		ScreenBuilder screen = new ScreenBuilder(TYPE).size(WIDTH, HEIGHT).title(since ? "Since you were away" : "What's new");
		screen.panel("frame", 0, 0, WIDTH, HEIGHT, Map.of(
			justfatlard.pandorical.api.ComponentType.PROP_BACKGROUND, FRAME_BACKGROUND,
			justfatlard.pandorical.api.ComponentType.PROP_BORDER, "flat",
			justfatlard.pandorical.api.ComponentType.PROP_BORDER_COLOR, FRAME_BORDER));

		int inner = WIDTH - PAD * 2;
		List<Row> rows = rows(changes, since, inner);

		if (rows.isEmpty()) {
			screen.text("none", PAD, PAD, "Nothing has changed since your last visit.");
		}

		int height = 0;
		for (Row row : rows) height += row.height();

		List<justfatlard.pandorical.protocol.ComponentDef> body = body(rows, inner);

		int listH = HEIGHT - PAD * 2 - 24;
		screen.scrollPanel("changes", PAD, PAD, inner, listH, Map.of(
			"item_height", String.valueOf(ROW),
			"visible_items", String.valueOf(listH / ROW),
			// Measured off what was actually laid out, so a heading or a wrapped note cannot leave
			// the last mod below the floor.
			"total_items", String.valueOf((height + ROW - 1) / ROW),
			"scroll_offset", "0",
			"show_scrollbar", String.valueOf(height > listH)), body);

		screen.button("done", WIDTH / 2 - 40, HEIGHT - PAD - 16, 80, 16,
			Map.of(justfatlard.pandorical.api.ComponentType.PROP_LABEL, "Done"));

		PandoricalApi.screens().open(player, screen.build());
	}

	static List<Row> rows(List<Changelog.Change> changes, boolean since, int width) {
		List<Row> rows = new ArrayList<>();
		if (since) {
			add(rows, changes, Changelog.Kind.HOUSE, "From the house", width);
			add(rows, changes, Changelog.Kind.ADDED, "New here", width);
			add(rows, changes, Changelog.Kind.UPDATED, "Changed", width);
			add(rows, changes, Changelog.Kind.REMOVED, "No longer here", width);
		} else {
			add(rows, changes, Changelog.Kind.HOUSE, "From the house", width);
			add(rows, changes, Changelog.Kind.UPDATED, "The latest from each mod", width);
		}
		return rows;
	}

	/** One component per row, a heading or a mod, laid out top to bottom. */
	static List<justfatlard.pandorical.protocol.ComponentDef> body(List<Row> rows, int width) {
		List<justfatlard.pandorical.protocol.ComponentDef> body = new ArrayList<>();
		int y = 0;
		int n = 0;
		for (Row row : rows) {
			body.add(row.draw(n++, y, width));
			y += row.height();
		}
		return body;
	}

	private static void add(List<Row> rows, List<Changelog.Change> changes,
			Changelog.Kind kind, String heading, int width) {
		List<Changelog.Change> mine = changes.stream().filter(c -> c.kind() == kind && !isQuiet(c)).toList();
		String quiet = kind == Changelog.Kind.UPDATED ? quiet(changes) : null;
		if (mine.isEmpty() && quiet == null) return;
		rows.add(new Heading(heading));
		for (Changelog.Change change : mine) rows.add(Entry.of(change, width));
		if (quiet != null) rows.add(new Quiet(quiet));
	}

	/** The line that stands for every update with nothing to tell, or null with none. */
	static @org.jspecify.annotations.Nullable String quiet(List<Changelog.Change> changes) {
		long quiet = changes.stream().filter(WhatsNewScreen::isQuiet).count();
		if (quiet == 0) return null;
		boolean others = changes.stream().anyMatch(c -> c.kind() == Changelog.Kind.UPDATED && !isQuiet(c));
		if (others) return "And " + (quiet == 1 ? "one" : String.valueOf(quiet)) + " more updated, with nothing you would notice.";
		return (quiet == 1 ? "One mod" : quiet + " mods") + " updated, with nothing you would notice.";
	}

	static boolean isQuiet(Changelog.Change change) {
		return change.kind() == Changelog.Kind.UPDATED && change.lines().isEmpty();
	}

	/** Every update with nothing to tell, said once after those that had something. */
	record Quiet(String text) implements Row {
		@Override public int height() { return LINE + ENTRY_GAP; }

		@Override
		public justfatlard.pandorical.protocol.ComponentDef draw(int n, int y, int width) {
			return new justfatlard.pandorical.api.ComponentBuilder("quiet" + n,
					justfatlard.pandorical.api.ComponentType.TEXT)
				.bounds(0, y, width, LINE)
				.prop(justfatlard.pandorical.api.ComponentType.PROP_TEXT, text)
				.prop(justfatlard.pandorical.api.ComponentType.PROP_COLOR, VERSION_COLOR).build();
		}
	}

	interface Row {
		int height();
		justfatlard.pandorical.protocol.ComponentDef draw(int n, int y, int width);
	}

	private record Heading(String text) implements Row {
		@Override public int height() { return HEADING_ABOVE + LINE + HEADING_BELOW; }

		@Override
		public justfatlard.pandorical.protocol.ComponentDef draw(int n, int y, int width) {
			return new justfatlard.pandorical.api.ComponentBuilder("head" + n,
					justfatlard.pandorical.api.ComponentType.TEXT)
				.bounds(0, y + HEADING_ABOVE, width, LINE)
				.prop(justfatlard.pandorical.api.ComponentType.PROP_TEXT, text)
				.prop(justfatlard.pandorical.api.ComponentType.PROP_COLOR, HEADING_COLOR).build();
		}
	}

	/**
	 * @param wrapped the note's lines broken to the width they are drawn in, worked out once so
	 *     {@link #height()} and {@link #draw} cannot disagree about how tall the entry is. They
	 *     were drawn unwrapped, one component per note, each clipped at the panel edge - so every
	 *     note read as its first few words and a hard stop.
	 */
	private record Entry(Changelog.Change change, List<String> wrapped) implements Row {
		static Entry of(Changelog.Change change, int width) {
			List<String> wrapped = new ArrayList<>();
			for (String line : change.lines()) wrapped.addAll(Glyphs.wrap(line, width - NOTE_INSET));
			if (wrapped.isEmpty()) wrapped.add("");
			return new Entry(change, wrapped);
		}

		/** The name, the versions and every line of the notes, as {@link #draw} lays them out, and the gap after. */
		@Override
		public int height() {
			return LINE * 2 + wrapped.size() * LINE + ENTRY_GAP;
		}

		/**
		 * The mod in a panel of its own that draws nothing, its lines placed inside it: the list
		 * holds one child a mod, where a line each put a day of releases past what a client takes.
		 */
		@Override
		public justfatlard.pandorical.protocol.ComponentDef draw(int n, int y, int width) {
			var entry = new justfatlard.pandorical.api.ComponentBuilder("entry" + n,
					justfatlard.pandorical.api.ComponentType.PANEL)
				.bounds(0, y, width, height())
				.prop(justfatlard.pandorical.api.ComponentType.PROP_BACKGROUND, "#00000000")
				.prop(justfatlard.pandorical.api.ComponentType.PROP_BORDER, "none");
			entry.child(new justfatlard.pandorical.api.ComponentBuilder("name" + n,
					justfatlard.pandorical.api.ComponentType.TEXT)
				.bounds(0, 0, width, LINE)
				.prop(justfatlard.pandorical.api.ComponentType.PROP_TEXT, change.name())
				.build());
			entry.child(new justfatlard.pandorical.api.ComponentBuilder("ver" + n,
					justfatlard.pandorical.api.ComponentType.TEXT)
				.bounds(0, LINE, width, LINE)
				.prop(justfatlard.pandorical.api.ComponentType.PROP_TEXT, versions())
				.prop(justfatlard.pandorical.api.ComponentType.PROP_COLOR, VERSION_COLOR).build());

			int at = LINE * 2;
			int i = 0;
			for (String line : wrapped) {
				entry.child(new justfatlard.pandorical.api.ComponentBuilder("note" + n + "_" + i++,
						justfatlard.pandorical.api.ComponentType.TEXT)
					.bounds(NOTE_INSET, at, width - NOTE_INSET, LINE)
					.prop(justfatlard.pandorical.api.ComponentType.PROP_TEXT, line)
					.prop(justfatlard.pandorical.api.ComponentType.PROP_COLOR, NOTE_COLOR).build());
				at += LINE;
			}
			return entry.build();
		}

		/** The versions, which is all there is to say when the mod said nothing. */
		private String versions() {
			return change.versions();
		}
	}
}
