package justfatlard.pandorical.protocol;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * Where on a walkable structure the player stands, in its own unturned frame, sent ahead of their
 * position whenever it changes: an empty id once they stand on none. Only their client knows. The
 * position it sends is measured against the deck it draws, which is behind the server's by their
 * ping and the blend, so neither the server nor another client can work the spot back out of it.
 */
public record StandOnStructureC2S(String structureId, double x, double y, double z) implements CustomPacketPayload {
    public static final Type<StandOnStructureC2S> TYPE =
        new Type<>(Identifier.fromNamespaceAndPath("pandorical", "stand_on_structure"));
    public static final StreamCodec<ByteBuf, StandOnStructureC2S> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.stringUtf8(256), StandOnStructureC2S::structureId,
        ByteBufCodecs.DOUBLE, StandOnStructureC2S::x,
        ByteBufCodecs.DOUBLE, StandOnStructureC2S::y,
        ByteBufCodecs.DOUBLE, StandOnStructureC2S::z,
        StandOnStructureC2S::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
