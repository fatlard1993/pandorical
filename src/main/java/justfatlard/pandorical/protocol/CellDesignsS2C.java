package justfatlard.pandorical.protocol;

import io.netty.buffer.ByteBuf;
import justfatlard.pandorical.api.CellsDrawing;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;
import java.util.UUID;

/**
 * Builds a {@link BlockCellsS2C} may name from here on, each sent to a client once however many
 * blocks hold it. A build is named by what it is made of ({@link justfatlard.pandorical.push.BuildName}),
 * so the same one has the same name on every server and after every restart.
 */
public record CellDesignsS2C(List<Design> designs) implements CustomPacketPayload {
    public static final Type<CellDesignsS2C> TYPE =
        new Type<>(Identifier.fromNamespaceAndPath("pandorical", "cell_designs"));

    private static final int MAX_CELLS = CellsDrawing.MAX_SIZE * CellsDrawing.MAX_SIZE * CellsDrawing.MAX_SIZE;

    /** One build, as {@link CellsDrawing} lays it out: its blocks alone, not how any copy of it stands. */
    public record Design(UUID id, int n, int height, List<BlockState> palette, byte[] cells) {
        public static final StreamCodec<ByteBuf, Design> STREAM_CODEC = StreamCodec.of(Design::write, Design::read);

        private static void write(ByteBuf buf, Design design) {
            UUIDUtil.STREAM_CODEC.encode(buf, design.id);
            ByteBufCodecs.VAR_INT.encode(buf, design.n);
            ByteBufCodecs.VAR_INT.encode(buf, design.height);
            ByteBufCodecs.VAR_INT.encode(buf, design.palette.size());
            for (BlockState state : design.palette) BlockStateCodec.STREAM_CODEC.encode(buf, state);
            ByteBufCodecs.byteArray(MAX_CELLS).encode(buf, design.cells);
        }

        private static Design read(ByteBuf buf) {
            UUID id = UUIDUtil.STREAM_CODEC.decode(buf);
            int n = ByteBufCodecs.VAR_INT.decode(buf);
            int height = ByteBufCodecs.VAR_INT.decode(buf);
            int states = ByteBufCodecs.VAR_INT.decode(buf);
            if (states < 0 || states > CellsDrawing.MAX_STATES) throw new IllegalArgumentException("a build with " + states + " states");
            BlockState[] palette = new BlockState[states];
            for (int i = 0; i < states; i++) palette[i] = BlockStateCodec.STREAM_CODEC.decode(buf);
            byte[] cells = ByteBufCodecs.byteArray(MAX_CELLS).decode(buf);
            return new Design(id, n, height, List.of(palette), cells);
        }
    }

    public static final StreamCodec<ByteBuf, CellDesignsS2C> STREAM_CODEC = StreamCodec.composite(
        Design.STREAM_CODEC.apply(ByteBufCodecs.list()), CellDesignsS2C::designs,
        CellDesignsS2C::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
