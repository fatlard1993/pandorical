package justfatlard.pandorical.protocol;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** {@code texture} is a full identifier with extension; empty takes the ring off. */
public record EntityHeadRingS2C(int entityId, String texture) implements CustomPacketPayload {
	public static final Type<EntityHeadRingS2C> TYPE = new Type<>(Identifier.fromNamespaceAndPath("pandorical", "entity_head_ring"));

	public static final StreamCodec<ByteBuf, EntityHeadRingS2C> STREAM_CODEC = StreamCodec.composite(
		ByteBufCodecs.VAR_INT, EntityHeadRingS2C::entityId,
		ByteBufCodecs.stringUtf8(256), EntityHeadRingS2C::texture,
		EntityHeadRingS2C::new);

	@Override
	public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
