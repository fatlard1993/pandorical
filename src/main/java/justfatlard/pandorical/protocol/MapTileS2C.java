package justfatlard.pandorical.protocol;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * One square picture of a {@code tile_map} on an open screen, in answer to the map asking for it or
 * because it has changed since. An empty picture says there is nothing to draw there.
 */
public record MapTileS2C(String screenId, String componentId, int level, int x, int y, byte[] png) implements CustomPacketPayload {
    /** The largest picture sent, inside the game's limit of a megabyte for a whole payload. */
    public static final int MAX_BYTES = 1_000_000;

    public static final Type<MapTileS2C> TYPE =
        new Type<>(Identifier.fromNamespaceAndPath("pandorical", "map_tile"));

    public static final StreamCodec<ByteBuf, MapTileS2C> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.STRING_UTF8, MapTileS2C::screenId,
        ByteBufCodecs.STRING_UTF8, MapTileS2C::componentId,
        ByteBufCodecs.VAR_INT, MapTileS2C::level,
        ByteBufCodecs.INT, MapTileS2C::x,
        ByteBufCodecs.INT, MapTileS2C::y,
        ByteBufCodecs.byteArray(MAX_BYTES), MapTileS2C::png,
        MapTileS2C::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
