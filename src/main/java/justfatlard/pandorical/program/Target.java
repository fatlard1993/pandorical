package justfatlard.pandorical.program;

/**
 * Where a step acts: one exact block, written {@code 12 64 -3}, or the nearest block matching an id or
 * tag, written {@code nearest #buttons}, found as the step starts; {@code nearest grown wheat} only a
 * crop at its last age; or {@code home}, where the worker was given its program.
 */
public sealed interface Target {

	record At(int x, int y, int z) implements Target {
		@Override
		public String toString() {
			return this.x + " " + this.y + " " + this.z;
		}
	}

	/** Where the worker was given its program ({@link justfatlard.pandorical.api.Worker#home}): a post to keep to. */
	record Home() implements Target {
		@Override
		public String toString() {
			return "home";
		}
	}

	/** The player who clicked, while a click's lines run: a hand to take from or give to, someone to look at. */
	record Clicker() implements Target {
		@Override
		public String toString() {
			return "clicker";
		}
	}

	record Nearest(BlockMatch block, boolean grown) implements Target {
		public Nearest(BlockMatch block) {
			this(block, false);
		}

		@Override
		public String toString() {
			return "nearest " + (this.grown ? "grown " : "") + this.block;
		}
	}
}
