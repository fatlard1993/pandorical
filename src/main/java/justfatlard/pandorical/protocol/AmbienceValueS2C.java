package justfatlard.pandorical.protocol;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * A number for the client's richer ambience, read by strands as {@code value("name")}: how
 * corrupted the land is, how near something is. Zero takes it away.
 */
public record AmbienceValueS2C(String name, float value) implements CustomPacketPayload {
    public static final Type<AmbienceValueS2C> TYPE =
        new Type<>(Identifier.fromNamespaceAndPath("pandorical", "ambience_value"));

    public static final StreamCodec<ByteBuf, AmbienceValueS2C> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.STRING_UTF8, AmbienceValueS2C::name,
        ByteBufCodecs.FLOAT, AmbienceValueS2C::value,
        AmbienceValueS2C::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
