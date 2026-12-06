package justfatlard.pandorical.program;

import java.util.Set;

/**
 * What an {@code if} line asks of the world, there and then, without walking anywhere to ask it. Asked of
 * {@code nearest}, a condition about a place holds when any matching block in range answers yes.
 */
public sealed interface Condition {

	/** The words a condition can be on its own, with nothing about a place. */
	Set<String> WORDS = Set.of("day", "night", "raining", "hurt", "exposed", "weathered", "oxidized");

	/** A block powered, as a trigger reads it. */
	record Powered(Target at) implements Condition {
		@Override
		public String toString() {
			return "powered " + this.at;
		}
	}

	/** Redstone strength past a number: a comparator's output, a wire's power, or what a comparator would read off the block. */
	record Power(Target at, int above) implements Condition {
		@Override
		public String toString() {
			return "power " + this.at + " above " + this.above;
		}
	}

	/** At least {@code count} of a matching item in the worker's hand. {@code holding any} is holding anything at all. */
	record Holding(int count, ItemMatch item) implements Condition {
		@Override
		public String toString() {
			return "holding " + (this.count > 1 ? this.count + " " : "") + this.item;
		}
	}

	/** What the player who clicked holds in their hand: at least {@code count} of a match. */
	record ClickerHolding(int count, ItemMatch item) implements Condition {
		@Override
		public String toString() {
			return "clicker holding " + (this.count > 1 ? this.count + " " : "") + this.item;
		}
	}

	/** A container it may open holds at least {@code count} of a matching item, all its slots together. */
	record Has(Target at, int count, ItemMatch item) implements Condition {
		@Override
		public String toString() {
			return this.at + " has " + (this.count > 1 ? this.count + " " : "") + this.item;
		}
	}

	/** The block there is one of these. */
	record Is(Target at, BlockMatch block) implements Condition {
		@Override
		public String toString() {
			return this.at + " is " + this.block;
		}
	}

	/**
	 * A state of the block there: {@code grown} (a crop at its last age), {@code full} or {@code empty} (a
	 * container), {@code open} (a door, gate or trapdoor).
	 */
	record IsState(Target at, String state) implements Condition {
		public static final Set<String> STATES = Set.of("grown", "full", "empty", "open");

		@Override
		public String toString() {
			return this.at + " is " + this.state;
		}
	}

	/** Someone near: {@code player}, a player's name, a mob's id or tag, or several of those between commas, any of them. */
	record Near(String who) implements Condition {
		@Override
		public String toString() {
			return this.who + " near";
		}
	}

	/** Items lying on the ground at a place. */
	record ItemsNear(Target at) implements Condition {
		@Override
		public String toString() {
			return "items near " + this.at;
		}
	}

	/** One of {@link #WORDS}: the time, the weather, or the worker itself (hurt; a golem's copper exposed, weathered or oxidized, or further, answered by the worker). */
	record Word(String word) implements Condition {
		@Override
		public String toString() {
			return this.word;
		}
	}

	/** The other way round. */
	record Not(Condition inner) implements Condition {
		@Override
		public String toString() {
			return "not " + this.inner;
		}
	}
}
