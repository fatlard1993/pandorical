package justfatlard.pandorical.protocol;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** While this entity is in the client's world, the block entity here is not drawn: the entity is what it looks like. */
public record DrawnInsteadS2C(int entityId, BlockPos pos) implements CustomPacketPayload {

    public static final Type<DrawnInsteadS2C> TYPE = new Type<>(Identifier.fromNamespaceAndPath("pandorical", "drawn_instead"));

    public static final StreamCodec<ByteBuf, DrawnInsteadS2C> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_INT, DrawnInsteadS2C::entityId,
        BlockPos.STREAM_CODEC, DrawnInsteadS2C::pos,
        DrawnInsteadS2C::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
