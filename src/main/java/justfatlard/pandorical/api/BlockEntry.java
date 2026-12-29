package justfatlard.pandorical.api;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * One block of a structure. With a {@code drawing}, a client with the {@code "structure_cells"}
 * capability draws that build in its place; every other client, and everything but the drawing,
 * takes the block. {@link StructureDrawings#entry} attaches whatever drawing a mod registered.
 *
 * @param signWords what is written on a sign, as the game saves it, which {@link StructureDrawings#entry}
 *                  also attaches: a client is told of blocks, not of what is saved with them
 */
public record BlockEntry(RelPos pos, BlockState state, @Nullable CellsDrawing drawing, @Nullable CompoundTag signWords) {
    public BlockEntry(RelPos pos, BlockState state, @Nullable CellsDrawing drawing) {
        this(pos, state, drawing, null);
    }

    public BlockEntry(RelPos pos, BlockState state) {
        this(pos, state, null, null);
    }
}
