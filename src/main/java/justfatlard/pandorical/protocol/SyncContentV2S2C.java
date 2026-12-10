package justfatlard.pandorical.protocol;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * The play-phase fallback of the content sync, in the packed layout of
 * {@link SyncContentConfigV2S2C} and cut into chunks by {@link ContentChunks#forPlay}, so it never
 * outgrows one payload however much content the server has. {@link SyncContentS2C} was one payload
 * of every state's shapes in full, and past the limit reached nobody.
 *
 * <p>Sent to a client that registers this channel; any other gets {@link SyncContentS2C}.
 */
public record SyncContentV2S2C(SyncContentConfigS2C content) implements CustomPacketPayload {
    public static final Type<SyncContentV2S2C> TYPE =
        new Type<>(Identifier.fromNamespaceAndPath("pandorical", "sync_content_v2"));

    public static final StreamCodec<ByteBuf, SyncContentV2S2C> STREAM_CODEC =
        SyncContentConfigV2S2C.STREAM_CODEC.map(
            packed -> new SyncContentV2S2C(packed.content()),
            chunk -> new SyncContentConfigV2S2C(chunk.content()));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
