package justfatlard.pandorical.program;

import java.util.regex.Pattern;

/** The small vocabulary of a program's text, shared by the parts that read it. */
final class Words {
	private Words() {}

	private static final Pattern ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");

	/** An id as it is printed: bare when it is Minecraft's, as a bare name is read back as Minecraft's. */
	static String shown(String id) {
		return id.startsWith("minecraft:") ? id.substring("minecraft:".length()) : id;
	}

	static String namespaced(String word) {
		String id = word.contains(":") ? word : "minecraft:" + word;
		if (!ID.matcher(id).matches()) throw new IllegalArgumentException("'" + word + "' is not a block or item id");
		return id;
	}
}
