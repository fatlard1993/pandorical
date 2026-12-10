package justfatlard.pandorical.protocol;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * A real sound too far off for the game to send: where it was and how loud, for the client's
 * richer ambience to play late and dull from that way.
 */
public record FarSoundS2C(Identifier sound, double x, double y, double z, float loudness) implements CustomPacketPayload {
    public static final Type<FarSoundS2C> TYPE =
        new Type<>(Identifier.fromNamespaceAndPath("pandorical", "far_sound"));

    public static final StreamCodec<ByteBuf, FarSoundS2C> STREAM_CODEC = StreamCodec.composite(
        Identifier.STREAM_CODEC, FarSoundS2C::sound,
        ByteBufCodecs.DOUBLE, FarSoundS2C::x,
        ByteBufCodecs.DOUBLE, FarSoundS2C::y,
        ByteBufCodecs.DOUBLE, FarSoundS2C::z,
        ByteBufCodecs.FLOAT, FarSoundS2C::loudness,
        FarSoundS2C::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
