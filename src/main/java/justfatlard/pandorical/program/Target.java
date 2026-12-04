package justfatlard.pandorical.program;

/**
 * Where a step acts: one exact block, written {@code 12 64 -3}, or the nearest block matching an id or
 * tag, written {@code nearest #buttons}, found as the step starts; {@code nearest grown wheat} only a
 * crop at its last age.
 */
public sealed interface Target {

	record At(int x, int y, int z) implements Target {
		@Override
		public String toString() {
			return this.x + " " + this.y + " " + this.z;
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
