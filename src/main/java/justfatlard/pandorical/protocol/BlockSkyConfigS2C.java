package justfatlard.pandorical.protocol;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.List;

/**
 * The server's blocks that let the sky's light down through them although their outline is a whole
 * block: glass, or a block that is really whatever was built in it. A client without the mod judges
 * by the outline, and would take a level off the light inside. Ahead of the content, so the
 * stand-ins are built knowing it.
 */
public record BlockSkyConfigS2C(List<String> blocks) implements CustomPacketPayload {
    public static final Type<BlockSkyConfigS2C> TYPE =
        new Type<>(Identifier.fromNamespaceAndPath("pandorical", "block_sky"));

    public static final StreamCodec<ByteBuf, BlockSkyConfigS2C> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), BlockSkyConfigS2C::blocks,
        BlockSkyConfigS2C::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
