package justfatlard.pandorical.api;

import java.util.function.BiPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * A word on a block position that every client can read, for what a block's state cannot carry.
 *
 * <p>Kept in memory per level and told to every player who has the block's chunk, as the chunk
 * reaches them and as marks change. Not saved: to keep a mark across a restart, keep your own
 * record and mark again when the level loads.
 */
public interface BlockMarkApi {
    /**
     * A fence or wall that joins nothing beside it, and nothing beside it joins to it, on server
     * and client alike. Marking a block already standing does not reshape it: update it and its
     * neighbours ({@code Block.updateFromNeighbourShapes}) after marking.
     */
    String POST = "post";

    /**
     * A fence gate hung as one leaf from its own left post, drawn open as that one leaf. Every
     * gate of a row carries the row's hinge. Unmarked, a gate opens as two leaves meeting in the
     * middle.
     */
    String GATE_HINGE_LEFT = "moredoor:gate_left";

    /** As {@link #GATE_HINGE_LEFT}, from the right post. */
    String GATE_HINGE_RIGHT = "moredoor:gate_right";

    /**
     * A square of a wide fence gate standing open, its blocks swung out along the leaf: the
     * hinge square and every square in front of it. Its {@link #GATE_HINGE_LEFT} or
     * {@link #GATE_HINGE_RIGHT} mark is the post its leaf hangs from.
     */
    String GATE_WIDE = "moredoor:gate_wide";

    /** A door leaf cut loose from the leaves beside it: drawn as its own door, not part of a bank. */
    String DOOR_DETACHED = "moredoor:detached";

    /** A door leaf that slides: drawn without a knob. */
    String DOOR_SLIDING = "moredoor:sliding";

    /** Name a mark of your own {@code yourmod:thing}. */
    void mark(ServerLevel level, BlockPos pos, String mark);

    void unmark(ServerLevel level, BlockPos pos, String mark);

    boolean isMarked(ServerLevel level, BlockPos pos, String mark);

    /**
     * Whether {@code pos} carries {@code mark}, read on whichever side asks: a server level's own
     * marks, or on a client the marks its server has told it. For code that runs on both, such as a
     * block's shape. Any other getter (a world-generation region, a mob's path region) belongs to
     * neither and reads as unmarked.
     */
    boolean isMarked(BlockGetter level, BlockPos pos, String mark);

    /**
     * The post a gate hangs from, its own {@code "left"} or {@code "right"} from its
     * {@link #GATE_HINGE_LEFT} or {@link #GATE_HINGE_RIGHT} mark, or null for a gate that opens as
     * two leaves. Read on either side, as {@link #isMarked(BlockGetter, BlockPos, String)}.
     */
    static @Nullable String gateSide(BlockGetter level, BlockPos pos) {
        return gateSide((at, mark) -> PandoricalApi.blockMarks().isMarked(level, at, mark), pos);
    }

    /** As {@link #gateSide(BlockGetter, BlockPos)}, with the marks read from {@code marks}. */
    static @Nullable String gateSide(BiPredicate<BlockPos, String> marks, BlockPos pos) {
        if (marks.test(pos, GATE_HINGE_LEFT)) return "left";
        if (marks.test(pos, GATE_HINGE_RIGHT)) return "right";
        return null;
    }

    /**
     * Which piece of an open wide gate's leaf this square is, read the same way wherever it is
     * asked: by the client to pick the square's model, and by a gate's outline and collision on
     * either side. Null when the gate is shut or is no part of a wide gate.
     *
     * <p>A wide gate opens by moving its blocks out along its leaf, each square marked
     * {@link #GATE_WIDE} with its leaf's hinge mark: {@code "hinge"} where the leaf starts with more
     * of it in front, {@code "hinge_tip"} where it starts and ends in one square, {@code "seg"} a
     * square swung out with more in front, {@code "tip"} the last. Reads one block away at most.
     */
    static @Nullable String gatePiece(BlockGetter level, BlockPos pos, BlockState state) {
        return gatePiece(level, pos, state, (at, mark) -> PandoricalApi.blockMarks().isMarked(level, at, mark));
    }

    /**
     * As {@link #gatePiece(BlockGetter, BlockPos, BlockState)}, with the marks read from
     * {@code marks}: for a getter that is not a level, such as a chunk section being drawn.
     */
    static @Nullable String gatePiece(BlockGetter level, BlockPos pos, BlockState state, BiPredicate<BlockPos, String> marks) {
        if (!state.getValue(FenceGateBlock.OPEN) || !marks.test(pos, GATE_WIDE)) return null;
        String side = gateSide(marks, pos);
        if (side == null) return null;
        Direction facing = state.getValue(FenceGateBlock.FACING);
        boolean behind = moreOfTheLeaf(level, pos.relative(facing.getOpposite()), state, side, marks);
        boolean ahead = moreOfTheLeaf(level, pos.relative(facing), state, side, marks);
        return behind ? (ahead ? "seg" : "tip") : (ahead ? "hinge" : "hinge_tip");
    }

    /** Whether the square at {@code at} is more of the same leaf as {@code mine}. */
    private static boolean moreOfTheLeaf(BlockGetter level, BlockPos at, BlockState mine, String side, BiPredicate<BlockPos, String> marks) {
        BlockState other = level.getBlockState(at);
        return other.getBlock() == mine.getBlock()
            && other.getValue(FenceGateBlock.OPEN)
            && other.getValue(FenceGateBlock.FACING) == mine.getValue(FenceGateBlock.FACING)
            && marks.test(at, GATE_WIDE)
            && side.equals(gateSide(marks, at));
    }
}
