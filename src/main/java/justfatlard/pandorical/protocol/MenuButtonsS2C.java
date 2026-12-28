package justfatlard.pandorical.protocol;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.List;

/** The buttons mods put on the container screen just opened, sent right after it. */
public record MenuButtonsS2C(int containerId, List<Button> buttons) implements CustomPacketPayload {

    /** {@code x} and {@code y} are from the panel's top left corner. */
    public record Button(String id, String item, String name, int x, int y) {
        static final StreamCodec<ByteBuf, Button> CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, Button::id,
            ByteBufCodecs.STRING_UTF8, Button::item,
            ByteBufCodecs.STRING_UTF8, Button::name,
            ByteBufCodecs.VAR_INT, Button::x,
            ByteBufCodecs.VAR_INT, Button::y,
            Button::new
        );
    }

    public static final Type<MenuButtonsS2C> TYPE =
        new Type<>(Identifier.fromNamespaceAndPath("pandorical", "menu_buttons"));

    public static final StreamCodec<ByteBuf, MenuButtonsS2C> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_INT, MenuButtonsS2C::containerId,
        Button.CODEC.apply(ByteBufCodecs.list(32)), MenuButtonsS2C::buttons,
        MenuButtonsS2C::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
