package justfatlard.pandorical.client.content;

import java.util.List;

/**
 * Whether a server's block can stand in as a {@link DynamicSlabBlock}. One always has
 * {@code SlabBlock}'s {@code type} and {@code waterlogged}, so it fits only a block that has both;
 * one without {@code waterlogged}, as a Minicraft miniature, built as a slab would hold twice the
 * server's states.
 */
final class SlabStandIn {
	private SlabStandIn() {}

	/** An older server that names no properties is taken at its base's word. */
	static boolean fits(boolean baseIsSlab, List<String> rawPropSpecs) {
		if (rawPropSpecs.isEmpty()) return baseIsSlab;
		if (!baseIsSlab && !hasSlabType(rawPropSpecs)) return false;
		return declares(rawPropSpecs, "type") && declares(rawPropSpecs, "waterlogged");
	}

	private static boolean hasSlabType(List<String> rawPropSpecs) {
		for (String spec : rawPropSpecs) {
			if (spec.startsWith("type:e:") && spec.contains("bottom") && spec.contains("top") && spec.contains("double")) {
				return true;
			}
		}
		return false;
	}

	private static boolean declares(List<String> rawPropSpecs, String name) {
		for (String spec : rawPropSpecs) {
			if (spec.equals(name) || spec.startsWith(name + ":")) return true;
		}
		return false;
	}
}
