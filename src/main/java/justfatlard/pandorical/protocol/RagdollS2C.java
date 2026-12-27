package justfatlard.pandorical.protocol;

import java.util.Optional;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

/**
 * This entity just died: draw it falling limp, from where the client has it.
 *
 * @param push   how it was going as it died, blocks a tick
 * @param leaves a block the death put down, not drawn and not bumped into until the fall is over
 * @param rest   the figure the fall ends as; empty, and it fades where it lies
 */
public record RagdollS2C(int entityId, Vec3 push, Optional<BlockPos> leaves, Optional<Rest> rest) implements CustomPacketPayload {

    /** A figure lying on its back, feet here, turned as an entity in the sleeping pose is by its yaw. */
    public record Rest(int figureId, Vec3 feet, float yaw) {
        static Rest read(FriendlyByteBuf buf) {
            return new Rest(buf.readVarInt(), readVec(buf), buf.readFloat());
        }

        static void write(FriendlyByteBuf buf, Rest rest) {
            buf.writeVarInt(rest.figureId);
            writeVec(buf, rest.feet);
            buf.writeFloat(rest.yaw);
        }
    }

    public static final Type<RagdollS2C> TYPE = new Type<>(Identifier.fromNamespaceAndPath("pandorical", "ragdoll"));

    public static final StreamCodec<FriendlyByteBuf, RagdollS2C> STREAM_CODEC = StreamCodec.of(
        (buf, value) -> {
            buf.writeVarInt(value.entityId);
            writeVec(buf, value.push);
            buf.writeOptional(value.leaves, (b, pos) -> b.writeBlockPos(pos));
            buf.writeOptional(value.rest, (b, rest) -> Rest.write((FriendlyByteBuf) b, rest));
        },
        buf -> new RagdollS2C(buf.readVarInt(), readVec(buf),
            buf.readOptional(b -> b.readBlockPos()), buf.readOptional(b -> Rest.read((FriendlyByteBuf) b))));

    private static Vec3 readVec(FriendlyByteBuf buf) {
        return new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
    }

    private static void writeVec(FriendlyByteBuf buf, Vec3 vec) {
        buf.writeDouble(vec.x);
        buf.writeDouble(vec.y);
        buf.writeDouble(vec.z);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
