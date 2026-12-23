package justfatlard.pandorical.program;

import java.util.ArrayList;
import java.util.List;

/**
 * What a worker (a copper golem, an NPC) does, as steps in order. The text form is what is saved and what a player edits: one
 * step a line, or several on a line split by {@code ;}, with {@code //} starting a comment. Printing a
 * parsed program gives the same steps back in one canonical spelling, so the blocks view and the text
 * view of one program never disagree. Minecraft's own ids print bare, as they are read: the text is
 * read in boxes a few words wide, and {@code minecraft:} before every name pushes the name out of them.
 *
 * <p>One line may say when it runs ({@link Trigger}); without one it runs over and over.
 *
 * <pre>
 * when powered 10 65 -3
 * take #logs from nearest chest
 * walk to 10 64 -3
 * put any into nearest barrel
 * use nearest #buttons
 * </pre>
 */
public record Program(Trigger trigger, List<Step> steps) {

	/** Longer than any honest routine; a program past this is a mistake or a bomb. */
	public static final int MOST_STEPS = 64;
	/** A minute, the longest single wait. */
	public static final int LONGEST_WAIT = 1200;
	/** The most times a {@code repeat} runs its lines. */
	public static final int MOST_REPEATS = 1000;
	/** The longest line a say step says, as chat's own limit. */
	public static final int LONGEST_SAID = 256;

	public Program {
		steps = List.copyOf(steps);
	}

	/** Steps that run over and over. */
	public Program(List<Step> steps) {
		this(new Trigger.Always(), steps);
	}

	/** One line of text that is not a step, and why. Lines count from 1. */
	public record Problem(int line, String message) {
		@Override
		public String toString() {
			return "line " + this.line + ": " + this.message;
		}
	}

	/** A parse: the program, or every problem in the text. Never both. */
	public record Parsed(Program program, List<Problem> problems) {
		public boolean ok() {
			return this.problems.isEmpty();
		}
	}

	public static Parsed parse(String text) {
		List<Step> steps = new ArrayList<>();
		List<Integer> stepLines = new ArrayList<>();
		List<Problem> problems = new ArrayList<>();
		Trigger trigger = new Trigger.Always();
		String[] lines = text.split("\\R", -1);
		for (int i = 0; i < lines.length; i++) {
			String line = lines[i];
			int comment = line.indexOf("//");
			if (comment >= 0) line = line.substring(0, comment);
			for (String part : line.split(";")) {
				String words = part.trim().toLowerCase(java.util.Locale.ROOT);
				if (words.isEmpty()) continue;
				try {
					// What a say step says keeps its case, where every other word is read lower case.
					if (words.equals("say") || words.startsWith("say ") || words.startsWith("say\t")) {
						steps.add(say(part.trim().substring(3).strip()));
						stepLines.add(i + 1);
						continue;
					}
					if (words.equals("ask") || words.startsWith("ask ") || words.startsWith("ask\t")) {
						steps.add(new Step.Ask(spoken("ask <words>", part.trim().substring(3).strip())));
						stepLines.add(i + 1);
						continue;
					}
					if (words.equals("choice") || words.startsWith("choice ") || words.startsWith("choice\t")) {
						steps.add(new Step.Choice(spoken("choice <words>", part.trim().substring(6).strip())));
						stepLines.add(i + 1);
						continue;
					}
					// Where a ship is sailed to is a name somebody gave it, kept as written.
					if (words.matches("sail\\s+to\\s+.*")) {
						steps.add(new Step.Sail(spoken("sail to <place>", part.trim().substring(4).strip().substring(2).strip())));
						stepLines.add(i + 1);
						continue;
					}
					String[] w = words.split("\\s+");
					if (w[0].equals("when") || w[0].equals("while")) {
						if (!(trigger instanceof Trigger.Always)) throw new IllegalArgumentException("only one when or while line");
						trigger = trigger(w);
					} else {
						steps.add(step(w));
						stepLines.add(i + 1);
					}
				} catch (IllegalArgumentException e) {
					problems.add(new Problem(i + 1, e.getMessage()));
				}
			}
		}
		if (steps.size() > MOST_STEPS) problems.add(new Problem(lines.length, "more than " + MOST_STEPS + " steps"));
		problems.addAll(unmatched(steps, stepLines));
		problems.sort(java.util.Comparator.comparingInt(Problem::line));
		return problems.isEmpty() ? new Parsed(new Program(trigger, steps), List.of()) : new Parsed(new Program(List.of()), List.copyOf(problems));
	}

	/** The canonical text: the trigger first, then one step a line, the lines inside a repeat or an if indented. */
	public String print() {
		StringBuilder out = new StringBuilder();
		if (!(this.trigger instanceof Trigger.Always)) out.append(this.trigger).append('\n');
		int depth = 0;
		for (Step step : this.steps) {
			if (step instanceof Step.End || step instanceof Step.Else || step instanceof Step.Choice) depth = Math.max(0, depth - 1);
			out.append("  ".repeat(depth)).append(step).append('\n');
			if (step instanceof Step.Repeat || step instanceof Step.If || step instanceof Step.Else
				|| step instanceof Step.On || step instanceof Step.Ask || step instanceof Step.Show || step instanceof Step.Choice) depth++;
		}
		return out.toString();
	}

	/**
	 * Where each control line goes, for a program that parsed: an {@code if} to its {@code else}, or its
	 * {@code end} without one; an {@code else} to its {@code end}; an {@code end} to what it ends; a
	 * {@code repeat} to its {@code end}. Every other step, -1.
	 */
	public static int[] partners(List<Step> steps) {
		int[] partner = new int[steps.size()];
		java.util.Arrays.fill(partner, -1);
		java.util.ArrayDeque<Integer> open = new java.util.ArrayDeque<>();
		for (int i = 0; i < steps.size(); i++) {
			switch (steps.get(i)) {
				case Step.Repeat repeat -> open.push(i);
				case Step.If check -> open.push(i);
				case Step.On on -> open.push(i);
				case Step.Ask ask -> open.push(i);
				case Step.Show show -> open.push(i);
				case Step.Else otherwise -> {
					int opener = open.pop();
					partner[opener] = i;
					open.push(i);
				}
				// An ask to its first choice, each choice to the next, the last to the end, as if and else chain.
				case Step.Choice choice -> {
					int opener = open.pop();
					partner[opener] = i;
					open.push(i);
				}
				case Step.End end -> {
					int opener = open.pop();
					partner[i] = opener;
					partner[opener] = i;
					// An if with an else ends at the end too: the else is what pointed here.
					if (steps.get(opener) instanceof Step.Else) {
						for (int j = opener - 1; j >= 0; j--) {
							if (partner[j] == opener && steps.get(j) instanceof Step.If) {
								partner[i] = j;
								break;
							}
						}
					}
				}
				default -> {}
			}
		}
		return partner;
	}

	/** Every end with nothing to end, else outside an if, and repeat or if never ended. */
	private static List<Problem> unmatched(List<Step> steps, List<Integer> lines) {
		List<Problem> problems = new ArrayList<>();
		java.util.ArrayDeque<Integer> open = new java.util.ArrayDeque<>();
		for (int i = 0; i < steps.size(); i++) {
			switch (steps.get(i)) {
				case Step.Repeat repeat -> open.push(i);
				case Step.If check -> open.push(i);
				case Step.Ask ask -> open.push(i);
				case Step.Show show -> open.push(i);
				case Step.On on -> {
					if (!open.isEmpty()) problems.add(new Problem(lines.get(i), verb(on) + " goes on its own, outside every repeat, if and other on"));
					open.push(i);
				}
				case Step.Choice choice -> {
					if (open.isEmpty() || !(steps.get(open.peek()) instanceof Step.Ask || steps.get(open.peek()) instanceof Step.Show
							|| steps.get(open.peek()) instanceof Step.Choice)) {
						problems.add(new Problem(lines.get(i), "choice belongs under an ask or a show"));
					} else {
						open.pop();
						open.push(i);
					}
				}
				case Step.Else otherwise -> {
					if (open.isEmpty() || !(steps.get(open.peek()) instanceof Step.If)) {
						problems.add(new Problem(lines.get(i), "else belongs inside an if, once"));
					} else {
						open.pop();
						open.push(i);
					}
				}
				case Step.End end -> {
					if (open.isEmpty()) problems.add(new Problem(lines.get(i), "end with no repeat, if, ask, show, on click or on horn to end"));
					else open.pop();
				}
				default -> {}
			}
		}
		for (int opener : open) {
			String what = switch (steps.get(opener)) {
				case Step.Repeat repeat -> "repeat";
				case Step.On on -> verb(on);
				case Step.Ask ask -> "ask";
				case Step.Show show -> "show";
				case Step.Choice choice -> "ask or show";
				default -> "if";
			};
			problems.add(new Problem(lines.get(opener), what + " with no end"));
		}
		return problems;
	}

	private static String verb(Step.On on) {
		return switch (on) {
			case Step.OnClick click -> "on click";
			case Step.OnHorn horn -> "on horn";
		};
	}

	/** What an ask asks or a choice offers: words, kept as written, no longer than a line of chat. */
	private static String spoken(String usage, String text) {
		if (text.isEmpty()) throw new IllegalArgumentException(usage);
		if (text.length() > LONGEST_SAID) throw new IllegalArgumentException("at most " + LONGEST_SAID + " characters");
		return text;
	}

	/** A player's name, a mob's id or a tag of them, as near and use on take one: which, the world says when it is asked. */
	private static Step say(String text) {
		if (text.isEmpty()) throw new IllegalArgumentException("say <words>");
		if (text.length() > LONGEST_SAID) throw new IllegalArgumentException("say at most " + LONGEST_SAID + " characters");
		return new Step.Say(text);
	}

	private static String who(String word) {
		if (word.startsWith("#")) return "#" + Words.shown(Words.namespaced(word.substring(1)));
		if (word.equals("player")) return word;
		return Words.shown(Words.namespaced(word));
	}

	/** Several, between commas, as one: {@code Alice,Bob} or {@code Alice, Bob}. */
	private static String whoList(String words) {
		List<String> each = new ArrayList<>();
		for (String one : words.split(",", -1)) {
			if (one.isBlank()) throw new IllegalArgumentException("a name between each comma");
			each.add(who(one.strip()));
		}
		return String.join(",", each);
	}

	private static Step step(String[] w) {
		return switch (w[0]) {
			case "take" -> {
				expect(w, 1, "take <item> from <where>");
				if (w.length > 3 && w[3].equals("from") && !w[2].equals("from")) {
					if (!(target(w, 4) instanceof Target.Clicker)) throw new IllegalArgumentException("a count is only for taking from clicker: take 1 emerald from clicker");
					yield new Step.Take(ItemMatch.parse(w[2]), new Target.Clicker(), count(w[1]));
				}
				int from = keyword(w, "from", "take <item> from <where>");
				yield new Step.Take(ItemMatch.parse(w[1]), target(w, from + 1));
			}
			case "put" -> {
				expect(w, 1, "put <item> into <where>");
				int into = keyword(w, "into", "put <item> into <where>");
				yield new Step.Put(ItemMatch.parse(w[1]), target(w, into + 1));
			}
			// Handing to the player who clicked reads as giving: the same step as put ... into clicker.
			case "give" -> {
				if (w.length != 4 || !w[2].equals("to") || !w[3].equals("clicker")) throw new IllegalArgumentException("give <item> to clicker");
				yield new Step.Put(ItemMatch.parse(w[1]), new Target.Clicker());
			}
			case "show" -> {
				if (w.length != 2 || net.minecraft.resources.Identifier.tryParse(w[1]) == null) throw new IllegalArgumentException("show <screen>, a screen file's id: mymod:forge");
				yield new Step.Show(net.minecraft.resources.Identifier.parse(w[1]).toString());
			}
			case "trade" -> {
				int at = keyword(w, "for", "trade <item> for [count] <item>");
				if (at != 2 || w.length < 4 || w.length > 5) throw new IllegalArgumentException("trade <item> for [count] <item>");
				yield w.length == 4 ? new Step.Trade(ItemMatch.parse(w[1]), 1, ItemMatch.parse(w[3]))
					: new Step.Trade(ItemMatch.parse(w[1]), count(w[3]), ItemMatch.parse(w[4]));
			}
			// press and flip were the two halves of use before it, and programs saved then still say them.
			case "use", "press", "flip" -> {
				if (w[0].equals("use") && w.length > 1 && w[1].equals("on")) {
					if (w.length != 4 || !w[2].equals("nearest")) throw new IllegalArgumentException("use on nearest <mob or #tag>");
					yield new Step.UseOn(who(w[3]));
				}
				yield new Step.Use(target(w, 1));
			}

			case "break" -> new Step.Break(target(w, 1));
			case "place" -> w.length > 1 && w[1].equals("on") ? new Step.PlaceOn(target(w, 2)) : new Step.Place(target(w, 1));
			case "pick" -> {
				String usage = "pick up <item>, or pick up <item> near <where>";
				if (w.length == 3 && w[1].equals("up")) yield new Step.PickUp(ItemMatch.parse(w[2]), null);
				if (w.length < 5 || !w[1].equals("up") || !w[3].equals("near")) throw new IllegalArgumentException(usage);
				yield new Step.PickUp(ItemMatch.parse(w[2]), target(w, 4));
			}
			case "throw" -> {
				if (w.length < 2 || !w[1].equals("toward")) throw new IllegalArgumentException("throw toward <where>");
				yield new Step.Throw(target(w, 2));
			}
			case "walk" -> {
				if (w.length < 2 || !w[1].equals("to")) throw new IllegalArgumentException("walk to <where>");
				yield new Step.Walk(target(w, 2));
			}
			case "look" -> {
				String usage = "look at <where>, or look at nearest <block, mob, player or #tag>";
				if (w.length < 3 || !w[1].equals("at")) throw new IllegalArgumentException(usage);
				yield new Step.Look(target(w, 2));
			}
			case "wait" -> {
				if (w.length != 2) throw new IllegalArgumentException("wait <ticks>");
				int ticks = number(w[1]);
				if (ticks < 1 || ticks > LONGEST_WAIT) throw new IllegalArgumentException("wait 1 to " + LONGEST_WAIT + " ticks");
				yield new Step.Wait(ticks);
			}
			case "sort" -> {
				if (w.length != 1) throw new IllegalArgumentException("sort takes nothing after it");
				yield new Step.Sort();
			}
			case "attack" -> {
				if (w.length != 3 || !w[1].equals("nearest")) throw new IllegalArgumentException("attack nearest <mob, #tag or monster>");
				if (w[2].equals("player")) throw new IllegalArgumentException("a worker attacks mobs, never players");
				yield new Step.Attack(who(w[2]));
			}
			case "on" -> {
				String usage = "on click, on click with <item>, on horn, or on horn <call>";
				if (w.length == 2 && w[1].equals("horn")) yield new Step.OnHorn(null);
				if (w.length == 3 && w[1].equals("horn")) yield Step.OnHorn.parse(w[2]);
				if (w.length == 2 && w[1].equals("click")) yield new Step.OnClick(null);
				if (w.length == 4 && w[1].equals("click") && w[2].equals("with")) yield new Step.OnClick(ItemMatch.parse(w[3]));
				throw new IllegalArgumentException(usage);
			}
			case "sail" -> throw new IllegalArgumentException("sail to <place>");
			case "statue" -> {
				if (w.length != 1) throw new IllegalArgumentException("statue takes nothing after it");
				yield new Step.Statue();
			}
			case "repeat" -> {
				if (w.length != 2) throw new IllegalArgumentException("repeat <times>");
				int times = number(w[1]);
				if (times < 1 || times > MOST_REPEATS) throw new IllegalArgumentException("repeat 1 to " + MOST_REPEATS + " times");
				yield new Step.Repeat(times);
			}
			case "if" -> new Step.If(condition(java.util.Arrays.copyOfRange(w, 1, w.length)));
			case "else" -> {
				if (w.length != 1) throw new IllegalArgumentException("else takes nothing after it");
				yield new Step.Else();
			}
			case "end" -> {
				if (w.length != 1) throw new IllegalArgumentException("end takes nothing after it");
				yield new Step.End();
			}
			default -> throw new IllegalArgumentException("'" + w[0] + "' is not a step: take, put, pick up, throw, use, use on, attack, break, place, place on, walk, wait, sort, statue, repeat, on click, on horn, ask, show, choice, give, trade, sail, if, else, end, or when/while powered");
		};
	}

	private static Trigger trigger(String[] w) {
		String usage = w[0] + " powered <where>";
		if (w.length < 2 || !w[1].equals("powered")) throw new IllegalArgumentException(usage);
		Target at = target(w, 2);
		return w[0].equals("when") ? new Trigger.WhenPowered(at) : new Trigger.WhilePowered(at);
	}

	private static final String CONDITIONS = "a condition: powered <where>, power <where> above <n>, holding <item>, clicker holding <item>, <where> has <item>, "
		+ "<where> is <block>, <where> is grown|full|empty|open, player near, <names or mobs> near, items near <where>, "
		+ "day, night, raining, hurt, exposed, weathered, oxidized; any of them after not";

	private static Condition condition(String[] w) {
		if (w.length == 0) throw new IllegalArgumentException(CONDITIONS);
		if (w[0].equals("not")) {
			if (w.length > 1 && w[1].equals("not")) throw new IllegalArgumentException("one not is enough");
			return new Condition.Not(condition(java.util.Arrays.copyOfRange(w, 1, w.length)));
		}
		if (w.length == 1 && Condition.WORDS.contains(w[0])) return new Condition.Word(w[0]);
		switch (w[0]) {
			case "powered" -> {
				return new Condition.Powered(target(w, 1));
			}
			case "power" -> {
				if (w.length < 4 || !w[w.length - 2].equals("above")) throw new IllegalArgumentException("power <where> above <0 to 14>");
				int above = number(w[w.length - 1]);
				if (above < 0 || above > 14) throw new IllegalArgumentException("power is 0 to 15, so above 0 to 14");
				return new Condition.Power(target(java.util.Arrays.copyOfRange(w, 1, w.length - 2), 0), above);
			}
			case "clicker" -> {
				if (w.length == 3 && w[1].equals("holding")) return new Condition.ClickerHolding(1, ItemMatch.parse(w[2]));
				if (w.length == 4 && w[1].equals("holding")) return new Condition.ClickerHolding(count(w[2]), ItemMatch.parse(w[3]));
				throw new IllegalArgumentException("clicker holding <item>, or clicker holding <count> <item>");
			}
			case "holding" -> {
				if (w.length == 2) return new Condition.Holding(1, ItemMatch.parse(w[1]));
				if (w.length == 3) return new Condition.Holding(count(w[1]), ItemMatch.parse(w[2]));
				throw new IllegalArgumentException("holding <item>, or holding <count> <item>");
			}
			case "items" -> {
				if (w.length < 3 || !w[1].equals("near")) throw new IllegalArgumentException("items near <where>");
				return new Condition.ItemsNear(target(w, 2));
			}

			default -> {}
		}
		if (w.length >= 2 && w[w.length - 1].equals("near")) {
			// A player's name or a mob's id, or several between commas: which, the world says when it is asked.
			String names = String.join(" ", java.util.Arrays.copyOfRange(w, 0, w.length - 1));
			if (w.length == 2 || names.contains(",")) return new Condition.Near(whoList(names.replace(" ", "")));
		}
		List<String> words = java.util.Arrays.asList(w);
		int has = words.indexOf("has");
		if (has > 0) {
			Target at = target(java.util.Arrays.copyOfRange(w, 0, has), 0);
			if (w.length == has + 2) return new Condition.Has(at, 1, ItemMatch.parse(w[has + 1]));
			if (w.length == has + 3) return new Condition.Has(at, count(w[has + 1]), ItemMatch.parse(w[has + 2]));
			throw new IllegalArgumentException("<where> has <item>, or <where> has <count> <item>");
		}
		int is = words.indexOf("is");
		if (is > 0) {
			Target at = target(java.util.Arrays.copyOfRange(w, 0, is), 0);
			if (w.length != is + 2) throw new IllegalArgumentException("<where> is <block or #tag>, or <where> is grown, full or empty");
			if (Condition.IsState.STATES.contains(w[is + 1])) return new Condition.IsState(at, w[is + 1]);
			return new Condition.Is(at, BlockMatch.parse(w[is + 1]));
		}
		throw new IllegalArgumentException(CONDITIONS);
	}

	private static int count(String word) {
		int count = number(word);
		if (count < 1) throw new IllegalArgumentException("a count is 1 or more");
		return count;
	}

	private static Target target(String[] w, int at) {
		int left = w.length - at;
		if (left == 2 && w[at].equals("nearest") && w[at + 1].equals("grown")) throw new IllegalArgumentException("nearest grown <crop>, a crop to look for");
		if (left == 2 && w[at].equals("nearest")) return new Target.Nearest(BlockMatch.parse(w[at + 1]));
		if (left == 3 && w[at].equals("nearest") && w[at + 1].equals("grown")) return new Target.Nearest(BlockMatch.parse(w[at + 2]), true);
		if (left == 3) return new Target.At(number(w[at]), number(w[at + 1]), number(w[at + 2]));
		if (left == 1 && w[at].equals("home")) return new Target.Home();
		if (left == 1 && w[at].equals("clicker")) return new Target.Clicker();
		throw new IllegalArgumentException("where is 'x y z', 'nearest <block or #tag>', 'nearest grown <crop>', 'home' or 'clicker'");
	}

	private static int keyword(String[] w, String keyword, String usage) {
		if (w.length < 3 || !w[2].equals(keyword)) throw new IllegalArgumentException(usage);
		return 2;
	}

	private static void expect(String[] w, int at, String usage) {
		if (w.length <= at) throw new IllegalArgumentException(usage);
	}

	private static int number(String word) {
		try {
			return Integer.parseInt(word);
		} catch (NumberFormatException e) {
			throw new IllegalArgumentException("'" + word + "' is not a whole number");
		}
	}
}
