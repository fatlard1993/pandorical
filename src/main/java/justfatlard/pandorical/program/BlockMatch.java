package justfatlard.pandorical.program;

/**
 * Which blocks a step means: one block by id, or every block in a tag. Written {@code stone}, {@code #logs}
 * or {@code some_mod:crate}; a bare name is {@code minecraft}'s. Kept as text here so a program reads
 * and writes without a world: whether the id or tag exists is the world's question, asked as it runs.
 */
public record BlockMatch(String id, boolean tag) {

	static BlockMatch parse(String word) {
		boolean tag = word.startsWith("#");
		String id = Words.namespaced(tag ? word.substring(1) : word);
		return new BlockMatch(id, tag);
	}

	@Override
	public String toString() {
		return (this.tag ? "#" : "") + Words.shown(this.id);
	}
}
