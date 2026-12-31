package justfatlard.pandorical.protocol;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * This entity is you for now: not drawn while you look out of it, and drawn in place of your own
 * figure when you look on from outside.
 *
 * @param entityId the entity, whether or not the client has it yet; 0 for yourself again
 */
public record InhabitS2C(int entityId) implements CustomPacketPayload {

    public static final InhabitS2C NOBODY = new InhabitS2C(0);

    public static final Type<InhabitS2C> TYPE = new Type<>(Identifier.fromNamespaceAndPath("pandorical", "inhabit"));

    public static final StreamCodec<ByteBuf, InhabitS2C> STREAM_CODEC =
        ByteBufCodecs.VAR_INT.map(InhabitS2C::new, InhabitS2C::entityId);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
