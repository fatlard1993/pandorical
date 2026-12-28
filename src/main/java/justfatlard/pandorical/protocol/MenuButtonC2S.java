package justfatlard.pandorical.protocol;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** A button from {@link MenuButtonsS2C} was pressed. */
public record MenuButtonC2S(int containerId, String id) implements CustomPacketPayload {

    public static final Type<MenuButtonC2S> TYPE =
        new Type<>(Identifier.fromNamespaceAndPath("pandorical", "menu_button"));

    public static final StreamCodec<ByteBuf, MenuButtonC2S> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_INT, MenuButtonC2S::containerId,
        ByteBufCodecs.stringUtf8(256), MenuButtonC2S::id,
        MenuButtonC2S::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
