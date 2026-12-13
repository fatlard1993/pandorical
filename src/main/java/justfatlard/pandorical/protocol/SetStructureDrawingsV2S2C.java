package justfatlard.pandorical.protocol;

import io.netty.buffer.ByteBuf;
import justfatlard.pandorical.api.CellsDrawing;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.List;

/**
 * {@link SetStructureDrawingsS2C} with each drawing's texture span ({@link CellsDrawing#textureSpan}):
 * the same entries, each followed by the span. Sent to a client that reads this channel; one that
 * has only the old channel is sent that, and draws every cell with its own textures.
 */
public record SetStructureDrawingsV2S2C(
    String structureId,
    List<Entry> entries
) implements CustomPacketPayload {
    public static final Type<SetStructureDrawingsV2S2C> TYPE =
        new Type<>(Identifier.fromNamespaceAndPath("pandorical", "structure_drawings_v2"));

    /** One block's drawing, laid out as the old channel lays it out, and how many cells one copy of a texture spans. */
    public record Entry(SetStructureDrawingsS2C.Entry drawing, int textureSpan) {
        public static final StreamCodec<ByteBuf, Entry> STREAM_CODEC = StreamCodec.composite(
            SetStructureDrawingsS2C.Entry.STREAM_CODEC, Entry::drawing,
            ByteBufCodecs.VAR_INT, Entry::textureSpan,
            Entry::new
        );

        public static Entry of(int x, int y, int z, CellsDrawing drawing) {
            return new Entry(SetStructureDrawingsS2C.Entry.of(x, y, z, drawing), drawing.textureSpan());
        }
    }

    public static final StreamCodec<ByteBuf, SetStructureDrawingsV2S2C> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.STRING_UTF8, SetStructureDrawingsV2S2C::structureId,
        Entry.STREAM_CODEC.apply(ByteBufCodecs.list()), SetStructureDrawingsV2S2C::entries,
        SetStructureDrawingsV2S2C::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
