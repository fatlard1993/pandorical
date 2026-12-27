package justfatlard.pandorical.push;

import justfatlard.pandorical.api.CellsDrawing;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.world.level.block.state.BlockState;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import java.util.UUID;

/**
 * A build's name, from its size and the block in each cell and nothing else: blocks by the ids and
 * properties a world saves them by, numbered in the order the cells first use them. So it is the
 * same whoever made the build, whatever order its palette came in, and wherever and whenever the
 * name is worked out.
 */
public final class BuildName {
	private BuildName() {}

	public static UUID of(CellsDrawing build) {
		MessageDigest digest;
		try {
			digest = MessageDigest.getInstance("SHA-256");
		} catch (NoSuchAlgorithmException impossible) {
			throw new IllegalStateException(impossible);
		}
		digest.update((byte) build.n());
		digest.update((byte) build.height());
		List<BlockState> palette = build.palette();
		int[] numbered = new int[palette.size() + 1];
		int next = 0;
		for (byte cell : build.cells()) {
			int at = cell & 0xFF;
			if (at == 0) {
				digest.update((byte) 0);
				continue;
			}
			boolean first = numbered[at] == 0;
			if (first) numbered[at] = ++next;
			digest.update((byte) numbered[at]);
			if (first) {
				digest.update(BlockStateParser.serialize(palette.get(at - 1)).getBytes(StandardCharsets.UTF_8));
				digest.update((byte) 0);
			}
		}
		ByteBuffer hash = ByteBuffer.wrap(digest.digest());
		return new UUID(hash.getLong(), hash.getLong());
	}
}
