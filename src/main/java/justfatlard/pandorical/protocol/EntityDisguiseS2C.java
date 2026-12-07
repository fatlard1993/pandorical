package justfatlard.pandorical.protocol;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * Draw this entity as another kind of mob.
 *
 * @param mob    the entity type's id, {@code minecraft:pillager}; empty draws it as itself again
 */
public record EntityDisguiseS2C(int entityId, String mob) implements CustomPacketPayload {

    public static final Type<EntityDisguiseS2C> TYPE =
        new Type<>(Identifier.fromNamespaceAndPath("pandorical", "entity_disguise"));

    public static final StreamCodec<ByteBuf, EntityDisguiseS2C> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_INT, EntityDisguiseS2C::entityId,
        ByteBufCodecs.stringUtf8(256), EntityDisguiseS2C::mob,
        EntityDisguiseS2C::new
    );

    public static EntityDisguiseS2C clear(int entityId) {
        return new EntityDisguiseS2C(entityId, "");
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
