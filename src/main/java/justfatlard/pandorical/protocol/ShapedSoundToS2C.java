package justfatlard.pandorical.protocol;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * A shaped sound played to this player alone ({@code playShapedTo}), laid out as
 * {@link ShapedSoundS2C}. Its own channel so the client can tell it from one played to everyone
 * near: it is what is still heard while a screen hushes the rest ({@link HushScreenS2C}).
 */
public record ShapedSoundToS2C(ShapedSoundS2C sound) implements CustomPacketPayload {
    public static final Type<ShapedSoundToS2C> TYPE =
        new Type<>(Identifier.fromNamespaceAndPath("pandorical", "shaped_sound_to"));

    public static final StreamCodec<ByteBuf, ShapedSoundToS2C> STREAM_CODEC =
        ShapedSoundS2C.STREAM_CODEC.map(ShapedSoundToS2C::new, ShapedSoundToS2C::sound);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
