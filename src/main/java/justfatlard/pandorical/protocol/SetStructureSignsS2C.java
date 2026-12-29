package justfatlard.pandorical.protocol;

import io.netty.buffer.ByteBuf;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.List;

/** The words on a structure's signs, as the game saves them: {@code front_text} and {@code back_text}. */
public record SetStructureSignsS2C(
    String structureId,
    List<Entry> entries
) implements CustomPacketPayload {
    public static final Type<SetStructureSignsS2C> TYPE =
        new Type<>(Identifier.fromNamespaceAndPath("pandorical", "structure_signs"));

    public record Entry(int x, int y, int z, CompoundTag words) {
        public static final StreamCodec<ByteBuf, Entry> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, Entry::x,
            ByteBufCodecs.VAR_INT, Entry::y,
            ByteBufCodecs.VAR_INT, Entry::z,
            ByteBufCodecs.TRUSTED_COMPOUND_TAG, Entry::words,
            Entry::new
        );
    }

    public static final StreamCodec<ByteBuf, SetStructureSignsS2C> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.STRING_UTF8, SetStructureSignsS2C::structureId,
        Entry.STREAM_CODEC.apply(ByteBufCodecs.list()), SetStructureSignsS2C::entries,
        SetStructureSignsS2C::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
