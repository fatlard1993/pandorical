package justfatlard.pandorical.protocol;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Where on a walkable structure another player stands, as {@link StandOnStructureC2S} had it from them. */
public record StandsOnStructureS2C(int entityId, String structureId, double x, double y, double z) implements CustomPacketPayload {
    public static final Type<StandsOnStructureS2C> TYPE =
        new Type<>(Identifier.fromNamespaceAndPath("pandorical", "stands_on_structure"));
    public static final StreamCodec<ByteBuf, StandsOnStructureS2C> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_INT, StandsOnStructureS2C::entityId,
        ByteBufCodecs.stringUtf8(256), StandsOnStructureS2C::structureId,
        ByteBufCodecs.DOUBLE, StandsOnStructureS2C::x,
        ByteBufCodecs.DOUBLE, StandsOnStructureS2C::y,
        ByteBufCodecs.DOUBLE, StandsOnStructureS2C::z,
        StandsOnStructureS2C::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
