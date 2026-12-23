package justfatlard.pandorical.program;

/**
 * One thing a worker does. Each is an intent, not a motion: the worker finds its own way to where the
 * step acts, so a program survives a mob in the path or a door left open.
 */
public sealed interface Step {

	/**
	 * Take a whole stack of a matching item from a container, or from the clicker's hand all of it or
	 * just {@code count}. Needs an empty hand.
	 */
	record Take(ItemMatch item, Target from, int count) implements Step {
		/** The whole stack. */
		public static final int ALL = 0;

		public Take(ItemMatch item, Target from) {
			this(item, from, ALL);
		}

		@Override
		public String toString() {
			return "take " + (this.count == ALL ? "" : this.count + " ") + this.item + " from " + this.from;
		}
	}

	/**
	 * Hands the clicker what it holds for a price: on a trade screen where a mod provides one, the
	 * player putting the price in; otherwise taken from the player's hand.
	 */
	record Trade(ItemMatch gives, int count, ItemMatch wants) implements Step {
		@Override
		public String toString() {
			return "trade " + this.gives + " for " + (this.count == 1 ? "" : this.count + " ") + this.wants;
		}
	}

	/**
	 * Opens a screen written as a data file for the clicker; its choices name its buttons, and the one
	 * pressed runs, as an ask's choices do.
	 */
	record Show(String screen) implements Step {
		@Override
		public String toString() {
			return "show " + this.screen;
		}
	}

	/** Put what it holds into a container, if it matches. */
	record Put(ItemMatch item, Target into) implements Step {
		@Override
		public String toString() {
			// To the player who clicked it is giving, and printed so; put ... into clicker reads the same.
			return this.into instanceof Target.Clicker ? "give " + this.item + " to clicker" : "put " + this.item + " into " + this.into;
		}
	}

	/** Use a block as a hand would: a button pressed, a lever flipped. */
	record Use(Target at) implements Step {
		@Override
		public String toString() {
			return "use " + this.at;
		}
	}

	/** Break a block, as a copper pickaxe breaks it: at its speed, and with drops only where it is the right tool. */
	record Break(Target at) implements Step {
		@Override
		public String toString() {
			return "break " + this.at;
		}
	}

	/** Place the block it holds. */
	record Place(Target at) implements Step {
		@Override
		public String toString() {
			return "place " + this.at;
		}
	}

	/** Use what it holds on the nearest creature of a kind: shears on a sheep, a bucket on a cow. {@code who} as {@code near} takes it. */
	record UseOn(String who) implements Step {
		@Override
		public String toString() {
			return "use on nearest " + this.who;
		}
	}

	/** Items lying around a place, or with no place anywhere in the worker's reach. */
	record PickUp(ItemMatch item, @org.jspecify.annotations.Nullable Target near) implements Step {
		@Override
		public String toString() {
			return "pick up " + this.item + (this.near == null ? "" : " near " + this.near);
		}
	}

	/** Place the block it holds on top of a block, in the empty space above it: a sapling on grass, a torch on a post. */
	record PlaceOn(Target on) implements Step {
		@Override
		public String toString() {
			return "place on " + this.on;
		}
	}

	/** Throw the whole stack it holds toward a block, as a player throws with the drop key. */
	record Throw(Target toward) implements Step {
		@Override
		public String toString() {
			return "throw toward " + this.toward;
		}
	}

	/** Walk to a block, to stand on a pressure plate or simply to be somewhere. */
	record Walk(Target to) implements Step {
		@Override
		public String toString() {
			return "walk to " + this.to;
		}
	}

	/**
	 * Turn to face a place: a block, or the nearest of a kind. {@code nearest} also names a creature,
	 * {@code nearest player}, {@code nearest cow}, {@code nearest #raiders}, when no block goes by that
	 * name. Done at once; with nothing of the kind near, it goes on.
	 */
	record Look(Target at) implements Step {
		@Override
		public String toString() {
			return "look at " + this.at;
		}
	}

	/**
	 * Say a line in chat, to those near, as the worker. Only a worker that can speak does it (an NPC);
	 * any other fails the run. The text is kept as written, its case and all.
	 */
	record Say(String text) implements Step {
		@Override
		public String toString() {
			return "say " + this.text;
		}
	}

	/** Stand still for a number of ticks. */
	record Wait(int ticks) implements Step {
		@Override
		public String toString() {
			return "wait " + this.ticks;
		}
	}

	/** Runs the lines from here to its {@code end} this many times, then goes on. */
	record Repeat(int times) implements Step {
		@Override
		public String toString() {
			return "repeat " + this.times;
		}
	}

	/** Runs the lines up to its {@code else} or {@code end} only when the condition holds; else, the ones after the else. */
	record If(Condition condition) implements Step {
		@Override
		public String toString() {
			return "if " + this.condition;
		}
	}

	/** Where an {@code if}'s lines for when it does not hold begin. */
	record Else() implements Step {
		@Override
		public String toString() {
			return "else";
		}
	}

	/** Where a {@code repeat} or an {@code if} ends. */
	record End() implements Step {
		@Override
		public String toString() {
			return "end";
		}
	}

	/**
	 * Walk to the nearest of a kind ({@code attack nearest zombie}, {@code nearest #skeletons}, {@code nearest
	 * monster}) and hit it with what it holds, as a player swings, until it is dead or gone. Never a player
	 * nor anybody's pet. With none near, it goes on.
	 */
	record Attack(String who) implements Step {
		@Override
		public String toString() {
			return "attack nearest " + this.who;
		}
	}

	/** Become a statue where it stands, program and all, as only a worker that can does ({@link justfatlard.pandorical.api.Worker#handles}). */
	record Statue() implements Step {
		@Override
		public String toString() {
			return "statue";
		}
	}

	/**
	 * Lines up to their {@code end} that answer something a player does, run for that player as
	 * {@code clicker}. The routine steps over them, stops for them, and starts again from the top after.
	 */
	sealed interface On extends Step permits OnClick, OnHorn {}

	/**
	 * Lines run when a player right-clicks the worker, up to their {@code end}: {@code on click} for any
	 * hand, {@code on click with <item>} for one holding that. The first that matches, in the order
	 * written, runs; the routine steps over them, stops for one, and starts again from the top after.
	 */
	record OnClick(@org.jspecify.annotations.Nullable ItemMatch with) implements On {
		@Override
		public String toString() {
			return this.with == null ? "on click" : "on click with " + this.with;
		}
	}

	/**
	 * Lines run when a player blows a goat horn the worker can hear, as a click's are: {@code on horn} for
	 * any, {@code on horn ponder} for that call alone. {@code call} is one of {@link #CALLS}, or the
	 * whole id of an instrument from a datapack or a mod.
	 */
	record OnHorn(@org.jspecify.annotations.Nullable String call) implements On {
		/** The game's own, whose ids all end alike. */
		public static final java.util.List<String> CALLS = java.util.List.of("ponder", "sing", "seek", "feel", "admire", "call", "yearn", "dream");
		private static final String GAMES = "minecraft:", HORN = "_goat_horn";

		static OnHorn parse(String word) {
			String call = word.startsWith(GAMES) ? word.substring(GAMES.length()) : word;
			if (call.endsWith(HORN)) call = call.substring(0, call.length() - HORN.length());
			if (CALLS.contains(call)) return new OnHorn(call);
			if (!word.contains(":")) {
				throw new IllegalArgumentException("no horn '" + word + "': " + String.join(", ", CALLS));
			}
			return new OnHorn(Words.namespaced(word));
		}

		/** Whether it answers this instrument, null for one with no id of its own, which only a bare on horn does. */
		public boolean answers(@org.jspecify.annotations.Nullable String instrument) {
			return this.call == null || (this.call.contains(":") ? this.call : GAMES + this.call + HORN).equals(instrument);
		}

		@Override
		public String toString() {
			return this.call == null ? "on horn" : "on horn " + this.call;
		}
	}

	/**
	 * Ask the player who clicked, on a dialog screen: the text, and a button for each {@code choice}
	 * line up to its {@code end}. The lines under the choice pressed run; walked away from, it goes on
	 * past the end. The text is kept as written, its case and all.
	 */
	record Ask(String text) implements Step {
		@Override
		public String toString() {
			return "ask " + this.text;
		}
	}

	/** One answer to the {@code ask} above it, and the lines that run when it is chosen. Kept as written. */
	record Choice(String label) implements Step {
		@Override
		public String toString() {
			return "choice " + this.label;
		}
	}

	/**
	 * Take the helm of a ship and sail her to a place by the name it was given, with the player who
	 * clicked aboard, and wait until she is there. Whoever provides {@link justfatlard.pandorical.api.SailingApi}
	 * does the sailing. The name is kept as written.
	 */
	record Sail(String to) implements Step {
		@Override
		public String toString() {
			return "sail to " + this.to;
		}
	}

	/** File what it holds the way a sorting golem would. Only a worker that handles it does it; any other fails the run. */
	record Sort() implements Step {
		@Override
		public String toString() {
			return "sort";
		}
	}
}
