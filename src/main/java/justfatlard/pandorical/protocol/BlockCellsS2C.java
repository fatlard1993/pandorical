package justfatlard.pandorical.protocol;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.List;
import java.util.UUID;

/**
 * Which builds stand in which blocks of a chunk, told as {@link BlockShapesV2S2C} tells shapes:
 * {@code replace} is every one in the chunk, sent as the chunk itself is, and without it the
 * entries are changes. An entry with none clears its block. Every design named has gone before it
 * in a {@link CellDesignsS2C}.
 *
 * @param chunk the chunk's packed position
 */
public record BlockCellsS2C(Identifier dimension, long chunk, boolean replace, List<Entry> entries) implements CustomPacketPayload {
    public static final Type<BlockCellsS2C> TYPE =
        new Type<>(Identifier.fromNamespaceAndPath("pandorical", "block_cells"));

    /** One build in a block: raised this many blocks, turned this many quarters clockwise, and one copy of a texture spanning this many of its cells. */
    public record Stand(UUID design, float lift, int turns, int textureSpan) {
        public static final StreamCodec<ByteBuf, Stand> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, Stand::design,
            ByteBufCodecs.FLOAT, Stand::lift,
            ByteBufCodecs.VAR_INT, Stand::turns,
            ByteBufCodecs.VAR_INT, Stand::textureSpan,
            Stand::new);
    }

    public record Entry(long pos, List<Stand> stands) {
        public static final StreamCodec<ByteBuf, Entry> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.LONG, Entry::pos,
            Stand.STREAM_CODEC.apply(ByteBufCodecs.list()), Entry::stands,
            Entry::new);
    }

    public static final StreamCodec<ByteBuf, BlockCellsS2C> STREAM_CODEC = StreamCodec.composite(
        Identifier.STREAM_CODEC, BlockCellsS2C::dimension,
        ByteBufCodecs.LONG, BlockCellsS2C::chunk,
        ByteBufCodecs.BOOL, BlockCellsS2C::replace,
        Entry.STREAM_CODEC.apply(ByteBufCodecs.list()), BlockCellsS2C::entries,
        BlockCellsS2C::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
