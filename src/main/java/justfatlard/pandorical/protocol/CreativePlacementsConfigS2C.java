package justfatlard.pandorical.protocol;

import io.netty.buffer.ByteBuf;
import java.util.List;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * Where the server's creative tabs put each synced item: in which tab, straight after which item.
 * Sent in the configuration phase ahead of the content sync, so a client fills its tabs from it
 * rather than guessing a tab from the item's name. A channel of its own beside the content sync,
 * so a client without it is never sent it and goes on guessing as before.
 */
public record CreativePlacementsConfigS2C(List<Entry> placements) implements CustomPacketPayload {

    /** {@code item} in {@code tab}, straight after {@code after}; an empty {@code after} is the start of the tab. */
    public record Entry(String tab, String item, String after) {
        public static final StreamCodec<ByteBuf, Entry> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, Entry::tab,
            ByteBufCodecs.STRING_UTF8, Entry::item,
            ByteBufCodecs.STRING_UTF8, Entry::after,
            Entry::new);
    }

    public static final Type<CreativePlacementsConfigS2C> TYPE =
        new Type<>(Identifier.fromNamespaceAndPath("pandorical", "creative_placements"));

    public static final StreamCodec<ByteBuf, CreativePlacementsConfigS2C> STREAM_CODEC = StreamCodec.composite(
        Entry.STREAM_CODEC.apply(ByteBufCodecs.list()), CreativePlacementsConfigS2C::placements,
        CreativePlacementsConfigS2C::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
