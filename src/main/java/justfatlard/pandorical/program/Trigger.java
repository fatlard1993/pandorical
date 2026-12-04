package justfatlard.pandorical.program;

/**
 * When a program runs. Redstone is the language: whatever a player can wire to a block (a button, an
 * observer, a daylight sensor, a comparator reading a chest) can set a worker off, and nothing new has
 * to be learned to do it.
 */
public sealed interface Trigger {

	/** No trigger line: the program runs over and over, with a breath between runs. */
	record Always() implements Trigger {
		@Override
		public String toString() {
			return "";
		}
	}

	/**
	 * {@code when powered <where>}: one run each time the block becomes powered. A pulse during a run
	 * is kept for after it, so a button pressed while the worker is busy is not lost; more than one is
	 * still one.
	 */
	record WhenPowered(Target at) implements Trigger {
		@Override
		public String toString() {
			return "when powered " + this.at;
		}
	}

	/** {@code while powered <where>}: runs over and over for as long as the block is powered. */
	record WhilePowered(Target at) implements Trigger {
		@Override
		public String toString() {
			return "while powered " + this.at;
		}
	}
}
