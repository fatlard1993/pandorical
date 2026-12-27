package justfatlard.pandorical.client.renderer;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import justfatlard.pandorical.api.BoxShapes;
import justfatlard.pandorical.protocol.BlockShapesS2C;
import justfatlard.pandorical.protocol.BlockShapesV2S2C;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The shapes the server has set by position, built once into shapes as they arrive. Asked from
 * the hottest calls in the game, a block's shape and its collision, so the first question is one
 * flag: whether there are any at all.
 */
@Environment(EnvType.CLIENT)
public final class ClientBlockShapes {
    private ClientBlockShapes() {}

    /** World, then packed chunk, then packed position; never an empty chunk, so a world held is a shape held. */
    private static final Map<Identifier, Long2ObjectOpenHashMap<Long2ObjectOpenHashMap<VoxelShape>>> shapes = new HashMap<>();
    /** Whether any shape is set anywhere; read without a lock on every shape asked for. */
    public static volatile boolean any;
    /**
     * Where the shape set is less than a whole block. Chunks are drawn on threads of their own, which
     * cannot ask {@link #at}, and need only this of a shape: whether it shadows the blocks beside it.
     */
    private static final Set<Long> open = ConcurrentHashMap.newKeySet();
    /** The server speaks chunk by chunk, and says a chunk's shapes again whenever it sends the chunk. */
    private static boolean byChunk;

    public static void apply(BlockShapesS2C payload) {
        Minecraft client = Minecraft.getInstance();
        if (payload.replace()) {
            // The server only ever speaks of the world the player is in: what it held for any
            // world, this one included, is out of date, and its old positions' outlines with it.
            shapes.clear();
            Set<Long> kept = new HashSet<>();
            for (BlockShapesS2C.Entry entry : payload.entries()) kept.add(entry.pos());
            for (long pos : List.copyOf(open)) if (!kept.contains(pos)) shadow(client, payload.dimension(), pos, true);
        }
        add(client, payload.dimension(), payload.entries());
    }

    /** One chunk's shapes: all of them, dropping what was held there, or changes to them. */
    public static void apply(BlockShapesV2S2C payload) {
        byChunk = true;
        Minecraft client = Minecraft.getInstance();
        if (payload.replace()) {
            var level = shapes.get(payload.dimension());
            var before = level == null ? null : level.remove(payload.chunk());
            if (before != null) {
                // Those said again are left to add: taken away in between, a chunk drawn then would shadow them.
                for (BlockShapesS2C.Entry entry : payload.entries()) before.remove(entry.pos());
                for (long pos : before.keySet()) shadow(client, payload.dimension(), pos, true);
            }
        }
        add(client, payload.dimension(), payload.entries());
    }

    private static void add(Minecraft client, Identifier dimension, List<BlockShapesS2C.Entry> entries) {
        var level = shapes.computeIfAbsent(dimension, k -> new Long2ObjectOpenHashMap<>());
        for (BlockShapesS2C.Entry entry : entries) {
            long chunk = ChunkPos.pack(BlockPos.of(entry.pos()));
            if (entry.boxes().isEmpty()) {
                shadow(client, dimension, entry.pos(), true);
                var inChunk = level.get(chunk);
                if (inChunk != null) {
                    inChunk.remove(entry.pos());
                    if (inChunk.isEmpty()) level.remove(chunk);
                }
            } else {
                List<AABB> boxes = new ArrayList<>(entry.boxes().size());
                for (BlockShapesS2C.Box box : entry.boxes()) boxes.add(new AABB(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ()));
                VoxelShape shape = BoxShapes.union(boxes);
                level.computeIfAbsent(chunk, k -> new Long2ObjectOpenHashMap<>()).put(entry.pos(), shape);
                shadow(client, dimension, entry.pos(), Block.isShapeFullBlock(shape));
            }
        }
        settle();
    }

    /** The chunk left this client: its shapes come again with it, from a server that speaks by chunk. */
    public static void forgetChunk(Identifier dimension, long chunk) {
        if (!byChunk) return;
        var level = shapes.get(dimension);
        var gone = level == null ? null : level.remove(chunk);
        if (gone == null) return;
        open.removeAll(gone.keySet());
        settle();
    }

    /** The client changed world: every chunk comes again, with its shapes, from a server that speaks by chunk. */
    public static void forgetWorlds() {
        if (!byChunk) return;
        shapes.clear();
        open.clear();
        any = false;
    }

    private static void settle() {
        shapes.values().removeIf(Map::isEmpty);
        any = !shapes.isEmpty();
    }

    /**
     * Whether the block here shadows those beside it, as its state says, and them drawn again if that
     * changed. The game's own setBlocksDirty draws nothing again for a block whose state is the same.
     */
    private static void shadow(Minecraft client, Identifier dimension, long at, boolean shadows) {
        if (!(shadows ? open.remove(at) : open.add(at))) return;
        if (client.level == null || !client.level.dimension().identifier().equals(dimension)) return;
        int x = BlockPos.getX(at), y = BlockPos.getY(at), z = BlockPos.getZ(at);
        client.level.setSectionRangeDirty(SectionPos.blockToSectionCoord(x - 1), SectionPos.blockToSectionCoord(y - 1), SectionPos.blockToSectionCoord(z - 1),
            SectionPos.blockToSectionCoord(x + 1), SectionPos.blockToSectionCoord(y + 1), SectionPos.blockToSectionCoord(z + 1));
    }

    public static void clear() {
        shapes.clear();
        open.clear();
        any = false;
        byChunk = false;
    }

    /** Whether this position has a shape set that is less than a whole block; from any thread. */
    public static boolean open(BlockPos pos) {
        return any && open.contains(pos.asLong());
    }

    /** The shape set for this position in the world the client is in, or null; only on the client's own thread. */
    public static VoxelShape at(BlockPos pos) {
        Minecraft client = Minecraft.getInstance();
        if (client.level == null || !client.isSameThread()) return null;
        var level = shapes.get(client.level.dimension().identifier());
        var inChunk = level == null ? null : level.get(ChunkPos.pack(pos));
        return inChunk == null ? null : inChunk.get(pos.asLong());
    }
}
