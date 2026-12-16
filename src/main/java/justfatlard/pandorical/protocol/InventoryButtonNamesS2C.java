package justfatlard.pandorical.protocol;

import io.netty.buffer.ByteBuf;
import io.netty.handler.codec.DecoderException;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * What each inventory button is called, for the narrator and a tooltip. A channel of its own beside
 * {@link InventoryButtonsS2C}, whose shape clients already read: a client that has not declared this
 * one still gets its buttons, unnamed.
 */
public record InventoryButtonNamesS2C(List<Name> names) implements CustomPacketPayload {

    public static final Type<InventoryButtonNamesS2C> TYPE =
        new Type<>(Identifier.fromNamespaceAndPath("pandorical", "inventory_button_names"));

    public record Name(String namespace, String id, String name) {}

    private static final int MAX_NAMES = 32;
    private static final int MAX_NAME_LENGTH = 256;

    public static final StreamCodec<ByteBuf, InventoryButtonNamesS2C> STREAM_CODEC =
        new StreamCodec<>() {
            @Override
            public InventoryButtonNamesS2C decode(ByteBuf buf) {
                int count = ByteBufCodecs.VAR_INT.decode(buf);
                if (count < 0 || count > MAX_NAMES) {
                    throw new DecoderException("inventory button name count " + count + " exceeds " + MAX_NAMES);
                }
                List<Name> names = new ArrayList<>(count);
                for (int i = 0; i < count; i++) {
                    names.add(new Name(
                        ByteBufCodecs.STRING_UTF8.decode(buf),
                        ByteBufCodecs.STRING_UTF8.decode(buf),
                        ByteBufCodecs.stringUtf8(MAX_NAME_LENGTH).decode(buf)));
                }
                return new InventoryButtonNamesS2C(names);
            }

            @Override
            public void encode(ByteBuf buf, InventoryButtonNamesS2C value) {
                ByteBufCodecs.VAR_INT.encode(buf, value.names().size());
                for (Name name : value.names()) {
                    ByteBufCodecs.STRING_UTF8.encode(buf, name.namespace());
                    ByteBufCodecs.STRING_UTF8.encode(buf, name.id());
                    ByteBufCodecs.stringUtf8(MAX_NAME_LENGTH).encode(buf, name.name());
                }
            }
        };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
