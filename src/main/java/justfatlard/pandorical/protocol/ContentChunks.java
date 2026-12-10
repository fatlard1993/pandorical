package justfatlard.pandorical.protocol;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.network.codec.StreamCodec;

import java.util.ArrayList;
import java.util.List;

/**
 * Cutting the content sync into payloads that each fit, and putting it back together. Both phases
 * cut the same way; only the budget differs.
 */
public final class ContentChunks {
    private ContentChunks() {}

    /**
     * The play phase's ceiling for one payload: vanilla's cap on a custom payload, and the size
     * past which Fabric would want to split it. A single packet over it is the failure this class
     * exists to avoid.
     */
    public static final int PLAY_PAYLOAD_LIMIT = 1024 * 1024;

    /**
     * Entries per play-phase chunk, blocks and items each. Blocks and items share a chunk, and the
     * first chunk carries the stub lists, so this leaves the limit room for both.
     */
    public static final int PLAY_CHUNK_BUDGET = 320 * 1024;

    /**
     * Chunks by encoded size, since one entry can outweigh hundreds of others. An entry over the
     * budget alone still gets a chunk of its own.
     */
    public static <T> List<List<T>> intoChunks(List<T> entries, StreamCodec<ByteBuf, T> codec, int budget) {
        List<List<T>> chunks = new ArrayList<>();
        List<T> current = new ArrayList<>();
        long size = 0;

        for (T entry : entries) {
            int encoded = encodedSize(codec, entry);
            if (!current.isEmpty() && size + encoded > budget) {
                chunks.add(current);
                current = new ArrayList<>();
                size = 0;
            }
            current.add(entry);
            size += encoded;
        }
        if (!current.isEmpty()) chunks.add(current);

        return chunks.isEmpty() ? List.of(List.of()) : chunks;
    }

    public static <T> int encodedSize(StreamCodec<ByteBuf, T> codec, T value) {
        ByteBuf scratch = Unpooled.buffer();
        try {
            codec.encode(scratch, value);
            return scratch.readableBytes();
        } finally {
            scratch.release();
        }
    }

    /**
     * The play-phase sync as packed chunks under {@link #PLAY_PAYLOAD_LIMIT}. Only the first chunk
     * carries the registry-stub lists: {@link #join} reads them from there.
     */
    public static List<SyncContentV2S2C> forPlay(SyncContentS2C whole) {
        List<List<SyncContentS2C.BlockEntry>> blockChunks =
            intoChunks(whole.blocks(), SyncContentConfigV2S2C.BLOCK_ENTRY_ALONE, PLAY_CHUNK_BUDGET);
        List<List<SyncContentS2C.ItemEntry>> itemChunks =
            intoChunks(whole.items(), SyncContentS2C.ItemEntry.STREAM_CODEC, PLAY_CHUNK_BUDGET);
        int total = Math.max(blockChunks.size(), itemChunks.size());

        List<SyncContentV2S2C> chunks = new ArrayList<>(total);
        for (int i = 0; i < total; i++) {
            boolean first = i == 0;
            chunks.add(new SyncContentV2S2C(new SyncContentConfigS2C(
                i < blockChunks.size() ? blockChunks.get(i) : List.of(),
                i < itemChunks.size() ? itemChunks.get(i) : List.of(),
                i, total, whole.expectedAssetChunks(),
                first ? whole.entityTypes() : List.of(),
                first ? whole.blockEntityTypes() : List.of(),
                first ? whole.villagerProfessions() : List.of(),
                first ? whole.poiTypes() : List.of(),
                first ? whole.menuTypes() : List.of(),
                first ? whole.recipeBookCategories() : List.of(),
                whole.solidRails())));
        }
        return chunks;
    }

    /** Every chunk, in order, back into the one sync it was cut from. */
    public static SyncContentS2C join(List<SyncContentConfigS2C> chunks) {
        var blocks = new ArrayList<SyncContentS2C.BlockEntry>();
        var items = new ArrayList<SyncContentS2C.ItemEntry>();
        for (SyncContentConfigS2C chunk : chunks) {
            blocks.addAll(chunk.blocks());
            items.addAll(chunk.items());
        }
        SyncContentConfigS2C first = chunks.get(0);
        return new SyncContentS2C(blocks, items, first.expectedAssetChunks(),
            first.entityTypes(), first.blockEntityTypes(), first.villagerProfessions(),
            first.poiTypes(), first.menuTypes(), first.recipeBookCategories(), first.solidRails());
    }
}
