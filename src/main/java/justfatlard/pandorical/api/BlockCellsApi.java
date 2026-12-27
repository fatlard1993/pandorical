package justfatlard.pandorical.api;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;

/**
 * Builds drawn inside a block as part of the land: a client with the {@code "block_cells"}
 * capability draws them into the chunk's own mesh, with no entity, no draw of their own and
 * nothing done for them from frame to frame, however many stand there.
 *
 * <p>For a build standing still. Each change builds its part of the chunk again on every client
 * that has it, so one that changes every few ticks is better a structure ({@link StructureApi}).
 *
 * <p>They are drawn over the block's own model, by a block of a mod's own (a vanilla block draws
 * none), whose render shape has to be {@code MODEL}: give it an empty model to be the build and
 * nothing else. Each distinct build goes to a client once however many blocks hold it, turned or
 * raised as each block says.
 *
 * <p>Kept in memory only, per world, and told to every player who has the block's chunk, as
 * {@link BlockShapeApi} is: set them again as the block loads, and clear them when it goes.
 */
public interface BlockCellsApi {
    /** @param drawings what to draw there, in place of whatever was: at least one */
    void setCells(ServerLevel level, BlockPos pos, List<CellsDrawing> drawings);

    void clearCells(ServerLevel level, BlockPos pos);

    /** Whether this player's client draws them; one that does not has to be shown the build some other way. */
    boolean draws(ServerPlayer player);
}
