package justfatlard.pandorical.program;

import org.jspecify.annotations.Nullable;

/**
 * Which items a step means: any at all, one item by id, or every item in a tag. Written {@code any},
 * {@code cobblestone} or {@code #logs}; a bare name is {@code minecraft}'s.
 */
public record ItemMatch(@Nullable String id, boolean tag) {

	public static final ItemMatch ANY = new ItemMatch(null, false);

	public boolean isAny() {
		return this.id == null;
	}

	static ItemMatch parse(String word) {
		if (word.equals("any")) return ANY;
		boolean tag = word.startsWith("#");
		return new ItemMatch(Words.namespaced(tag ? word.substring(1) : word), tag);
	}

	@Override
	public String toString() {
		return this.id == null ? "any" : (this.tag ? "#" : "") + Words.shown(this.id);
	}
}
