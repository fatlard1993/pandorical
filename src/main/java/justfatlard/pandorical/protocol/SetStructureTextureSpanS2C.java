package justfatlard.pandorical.protocol;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** How many of a structure's blocks one copy of a texture spans: 1 is every block its own. */
public record SetStructureTextureSpanS2C(
    String structureId,
    int span
) implements CustomPacketPayload {
    public static final Type<SetStructureTextureSpanS2C> TYPE =
        new Type<>(Identifier.fromNamespaceAndPath("pandorical", "set_structure_texture_span"));

    public static final StreamCodec<ByteBuf, SetStructureTextureSpanS2C> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.STRING_UTF8, SetStructureTextureSpanS2C::structureId,
        ByteBufCodecs.VAR_INT, SetStructureTextureSpanS2C::span,
        SetStructureTextureSpanS2C::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
