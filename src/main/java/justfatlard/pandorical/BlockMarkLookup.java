package justfatlard.pandorical;

import justfatlard.pandorical.api.BlockMarkApi;
import justfatlard.pandorical.api.PandoricalApi;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelReader;

import java.util.function.BiPredicate;

/**
 * Block marks for code that runs on either side. The client sets {@link #client} at startup,
 * since common code cannot name client classes; the public read on either side is
 * {@link BlockMarkApi#isMarked(net.minecraft.world.level.BlockGetter, BlockPos, String)}.
 */
public final class BlockMarkLookup {
	private BlockMarkLookup() {}

	public static volatile BiPredicate<BlockPos, String> client = (pos, mark) -> false;

	/** {@link BlockMarkApi#isMarked(net.minecraft.world.level.BlockGetter, BlockPos, String)}, which reads {@link #client} on a client. */
	public static boolean has(LevelReader level, BlockPos pos, String mark) {
		return PandoricalApi.blockMarks().isMarked(level, pos, mark);
	}

	public static boolean isPost(LevelReader level, BlockPos pos) {
		return has(level, pos, BlockMarkApi.POST);
	}
}
