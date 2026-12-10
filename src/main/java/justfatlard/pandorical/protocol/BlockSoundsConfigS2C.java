package justfatlard.pandorical.protocol;

import io.netty.buffer.ByteBuf;
import java.util.List;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * What each synced block really sounds like, where its stand-in would sound otherwise.
 *
 * <p>A client builds a block it lacks from the settings of the base block named at registration,
 * sound set included, and plays its own player's steps, hits, breaks and falls from that stand-in;
 * everyone else hears the real block from the server. A base picked for its shape or behaviour (a
 * rail, a door, a slab) therefore split one block into two sounds. This carries the real block's
 * sound sets, so the stand-in plays them instead.
 *
 * <p>Sent in the configuration phase ahead of the content sync, only to a client that registered
 * the channel, and only for blocks whose sound differs from their base's. A channel of its own
 * beside the content sync: a client without it is never sent it and keeps its base's sounds.
 */
public record BlockSoundsConfigS2C(List<Entry> blocks) implements CustomPacketPayload {

    /**
     * One block's sound sets. {@code sets} holds each distinct set once, by id, with "" for a block
     * that makes no sound. {@code perState} indexes into it for each of the block's states in their
     * own order, and is empty when the block has one set for every state.
     */
    public record Entry(String block, List<String> sets, List<Integer> perState) {
        public static final StreamCodec<ByteBuf, Entry> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, Entry::block,
            ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), Entry::sets,
            ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), Entry::perState,
            Entry::new);

        /** The set state {@code index} sounds of, "" for none. */
        public String setOf(int index) {
            if (perState.isEmpty()) return sets.isEmpty() ? "" : sets.get(0);
            if (index < 0 || index >= perState.size()) return null;
            int at = perState.get(index);
            return at >= 0 && at < sets.size() ? sets.get(at) : null;
        }
    }

    public static final Type<BlockSoundsConfigS2C> TYPE =
        new Type<>(Identifier.fromNamespaceAndPath("pandorical", "block_sounds"));

    public static final StreamCodec<ByteBuf, BlockSoundsConfigS2C> STREAM_CODEC = StreamCodec.composite(
        Entry.STREAM_CODEC.apply(ByteBufCodecs.list()), BlockSoundsConfigS2C::blocks,
        BlockSoundsConfigS2C::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
