package justfatlard.pandorical.protocol;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * While the screen with this id is open, every other sound is hushed: only the sounds played to
 * this player alone and the screen's own clicks are heard. Sent after the screen itself, and only
 * to a client that registered this channel; one that did not gets the screen as before.
 */
public record HushScreenS2C(String screenId) implements CustomPacketPayload {
    public static final Type<HushScreenS2C> TYPE =
        new Type<>(Identifier.fromNamespaceAndPath("pandorical", "hush_screen"));

    public static final StreamCodec<ByteBuf, HushScreenS2C> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.STRING_UTF8, HushScreenS2C::screenId,
        HushScreenS2C::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
