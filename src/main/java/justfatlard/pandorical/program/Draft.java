package justfatlard.pandorical.program;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

/**
 * A program being edited: its lines of text, which both views of the screen edit. The blocks view
 * shows a line as its verb and fields and writes it back from them; the text view edits the line
 * itself. Neither holds anything the other cannot see, so switching views loses nothing, and a half
 * typed line stays exactly as typed until it parses.
 */
public final class Draft {

	/** A line taken apart for the blocks view: its verb, the fixed words between fields, and the fields. */
	public record Shape(String verb, List<String> joins, List<String> fields) {}

	/**
	 * Every verb, in the order the blocks view offers them. Not {@code say}, which only some workers
	 * can do: a line of it is shown and kept, but never offered to a worker that would fail on it.
	 */
	public static final List<String> VERBS = List.of("take", "put", "pick up", "throw", "use", "use on", "attack", "break", "place", "place on", "walk", "look", "wait", "sort", "statue", "repeat", "if", "else", "end", "when", "while", "on click", "on horn", "ask", "show", "choice", "trade", "sail");

	private final List<String> lines;

	public Draft(String text) {
		this.lines = new ArrayList<>();
		for (String line : text.split("\\R|;")) {
			if (!line.isBlank()) this.lines.add(line.strip());
		}
	}

	public List<String> lines() {
		return List.copyOf(this.lines);
	}

	public String text() {
		StringBuilder out = new StringBuilder();
		for (String line : this.lines) {
			if (!line.isBlank()) out.append(line.strip()).append('\n');
		}
		return out.toString();
	}

	public Program.Parsed parse() {
		return Program.parse(String.join("\n", this.lines));
	}

	/** The lines (counted from 0) that do not parse. */
	public Set<Integer> badLines() {
		Set<Integer> bad = new TreeSet<>();
		for (Program.Problem problem : this.parse().problems()) bad.add(problem.line() - 1);
		return bad;
	}

	/** Whether a fresh line of this verb comes with an {@code end} below it, as every line that opens a block does. */
	public static boolean opensBlock(String verb) {
		return switch (verb) {
			case "repeat", "if", "on click", "on horn", "ask", "show" -> true;
			default -> false;
		};
	}

	/** How deep in blocks each line sits, for the blocks view to indent it; lines that do not parse count too. */
	public List<Integer> depths() {
		List<Integer> depths = new ArrayList<>();
		int depth = 0;
		for (String line : this.lines) {
			String verb = line.strip().split("\\s+")[0].toLowerCase(Locale.ROOT);
			boolean between = verb.equals("else") || verb.equals("choice");
			if (verb.equals("end") || between) depth = Math.max(0, depth - 1);
			depths.add(depth);
			if (between || verb.equals("on") || opensBlock(verb)) depth++;
		}
		return depths;
	}

	/**
	 * Sets a line's text. Text with {@code ;} in it is several lines, as a program copied out of the game
	 * is written: pasted into one line, it becomes those lines.
	 */
	public void set(int line, String text) {
		if (line < 0 || line >= this.lines.size()) return;
		if (!text.contains(";")) {
			this.lines.set(line, text);
			return;
		}
		List<String> pasted = new ArrayList<>();
		for (String part : text.split(";")) {
			if (!part.isBlank()) pasted.add(part.strip());
		}
		this.lines.remove(line);
		this.lines.addAll(line, pasted.subList(0, Math.min(pasted.size(), Program.MOST_STEPS + 1 - this.lines.size())));
	}

	/** The program as one line, steps between {@code ;}: what is copied out of the game, and pasted or typed back in. */
	public static String oneLine(String text) {
		return String.join("; ", new Draft(text).lines);
	}

	public void add(String text) {
		if (this.lines.size() < Program.MOST_STEPS + 1) this.lines.add(text);
	}

	public void insert(int at, String text) {
		if (this.lines.size() < Program.MOST_STEPS + 1) this.lines.add(Math.max(0, Math.min(at, this.lines.size())), text);
	}

	public void remove(int line) {
		if (line >= 0 && line < this.lines.size()) this.lines.remove(line);
	}

	/** Moves a line one place up ({@code by} -1) or down (+1). */
	public void move(int line, int by) {
		int to = line + by;
		if (line < 0 || line >= this.lines.size() || to < 0 || to >= this.lines.size()) return;
		this.lines.add(to, this.lines.remove(line));
	}

	/** Sets one field of a line, by its shape, leaving the rest of the line as it was. */
	public void setField(int line, int field, String value) {
		if (line < 0 || line >= this.lines.size()) return;
		Shape shape = shape(this.lines.get(line));
		if (shape == null || field < 0 || field >= shape.fields().size()) return;
		List<String> fields = new ArrayList<>(shape.fields());
		fields.set(field, value.strip());
		this.lines.set(line, compose(shape.verb(), shape.joins(), fields));
	}

	/**
	 * A line as a verb and its fields, or null when it starts with no verb. Lenient: a field missing
	 * or wrong is an empty or wrong field, not a failure, so a line being typed still shows as blocks.
	 */
	public static Shape shape(String line) {
		String[] w = line.strip().split("\\s+");
		String verb = w[0].toLowerCase(Locale.ROOT);
		List<String> rest = Arrays.asList(w).subList(1, w.length);
		return switch (verb) {
			case "take" -> split(verb, "from", rest);
			case "put" -> split(verb, "into", rest);
			case "give" -> split(verb, "to", rest);
			case "trade" -> split(verb, "for", rest);
			case "place" -> !rest.isEmpty() && rest.get(0).equalsIgnoreCase("on")
				? new Shape("place on", List.of(), List.of(String.join(" ", rest.subList(1, rest.size()))))
				: new Shape(verb, List.of(), List.of(String.join(" ", rest)));
			case "pick" -> split("pick up", "near", !rest.isEmpty() && rest.get(0).equalsIgnoreCase("up") ? rest.subList(1, rest.size()) : rest);
			case "use" -> !rest.isEmpty() && rest.get(0).equalsIgnoreCase("on")
				? new Shape("use on", List.of("nearest"), List.of(after("nearest", rest.subList(1, rest.size()))))
				: new Shape(verb, List.of(), List.of(String.join(" ", rest)));
			case "break", "wait", "repeat", "if" -> new Shape(verb, List.of(), List.of(String.join(" ", rest)));
			case "else", "end" -> new Shape(verb, List.of(), List.of());
			case "press", "flip" -> new Shape("use", List.of(), List.of(String.join(" ", rest)));
			case "walk" -> new Shape(verb, List.of("to"), List.of(after("to", rest)));
			case "sail" -> new Shape(verb, List.of("to"), List.of(after("to", rest)));
			case "look" -> new Shape(verb, List.of("at"), List.of(after("at", rest)));
			case "say" -> new Shape(verb, List.of(), List.of(String.join(" ", rest)));
			case "throw" -> new Shape(verb, List.of("toward"), List.of(after("toward", rest)));
			case "when", "while" -> new Shape(verb, List.of("powered"), List.of(after("powered", rest)));
			case "sort", "statue" -> new Shape(verb, List.of(), List.of());
			case "on" -> !rest.isEmpty() && rest.get(0).equalsIgnoreCase("horn")
				? new Shape("on horn", List.of(), List.of(String.join(" ", rest.subList(1, rest.size()))))
				: new Shape("on click", List.of("with"), List.of(after("with", !rest.isEmpty() && rest.get(0).equalsIgnoreCase("click") ? rest.subList(1, rest.size()) : rest)));
			case "ask", "choice", "show" -> new Shape(verb, List.of(), List.of(String.join(" ", rest)));
			case "attack" -> new Shape(verb, List.of("nearest"), List.of(after("nearest", rest)));
			default -> null;
		};
	}

	/** Which of a verb's fields is a place, to be pointed at; -1 for a verb with none. */
	public static int placeField(String verb) {
		return switch (verb) {
			case "take", "put", "pick up" -> 1;
			case "walk", "look", "throw", "when", "while", "use", "break", "place", "place on" -> 0;
			default -> -1;
		};
	}

	/** A new line of this verb, with fields to start from. */
	public static String fresh(String verb, String here) {
		return switch (verb) {
			case "take" -> "take any from nearest chest";
			case "put" -> "put any into nearest chest";
			case "use" -> "use nearest #buttons";
			case "walk" -> "walk to " + here;
			case "look" -> "look at nearest player";
			case "say" -> "say Hello";
			case "throw" -> "throw toward " + here;
			case "pick up" -> "pick up any";
			case "use on" -> "use on nearest sheep";
			case "place on" -> "place on nearest grass_block";
			case "wait" -> "wait 20";
			case "sort" -> "sort";
			case "attack" -> "attack nearest monster";
			case "statue" -> "statue";
			case "on click", "on horn" -> verb;
			case "ask" -> "ask What can I do for you?";
			case "show" -> "show mymod:menu";
			case "choice" -> "choice Nothing, thanks";
			case "trade" -> "trade any for emerald";
			case "sail" -> "sail to Harbour Town";
			case "repeat" -> "repeat 2";
			case "if" -> "if holding any";
			case "else", "end" -> verb;
			case "when", "while" -> verb + " powered " + here;
			default -> verb + " " + here;
		};
	}

	private static Shape split(String verb, String join, List<String> rest) {
		int at = rest.indexOf(join);
		String item = at < 0 ? String.join(" ", rest) : String.join(" ", rest.subList(0, at));
		String where = at < 0 ? "" : String.join(" ", rest.subList(at + 1, rest.size()));
		return new Shape(verb, List.of(join), List.of(item, where));
	}

	private static String after(String word, List<String> rest) {
		List<String> tail = !rest.isEmpty() && rest.get(0).equalsIgnoreCase(word) ? rest.subList(1, rest.size()) : rest;
		return String.join(" ", tail);
	}

	private static String compose(String verb, List<String> joins, List<String> fields) {
		StringBuilder out = new StringBuilder(verb);
		if (verb.equals("take") || verb.equals("put") || verb.equals("give") || verb.equals("trade") || verb.equals("pick up")) {
			out.append(' ').append(fields.get(0));
			// Pick up's place may be left out: then the word before it goes too.
			if (!(verb.equals("pick up") && fields.get(1).isBlank())) out.append(' ').append(joins.get(0)).append(' ').append(fields.get(1));
		} else if (verb.equals("on click") && fields.get(0).isBlank()) {
			// Any hand: no item, and no word before one.
		} else {
			for (String join : joins) out.append(' ').append(join);
			for (String field : fields) out.append(' ').append(field);
		}
		return out.toString().replaceAll("\\s+", " ").strip();
	}
}
