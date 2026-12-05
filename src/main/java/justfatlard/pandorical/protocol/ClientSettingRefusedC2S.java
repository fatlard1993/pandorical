package justfatlard.pandorical.protocol;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * A client mod's check refused a value the server's screen handed it: why, and the value the
 * client kept, so the page can say so and stop showing the refused one.
 */
public record ClientSettingRefusedC2S(String modId, String key, String reason, String value) implements CustomPacketPayload {
    public static final Type<ClientSettingRefusedC2S> TYPE =
        new Type<>(Identifier.fromNamespaceAndPath("pandorical", "client_setting_refused"));

    public static final StreamCodec<ByteBuf, ClientSettingRefusedC2S> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.STRING_UTF8, ClientSettingRefusedC2S::modId,
        ByteBufCodecs.STRING_UTF8, ClientSettingRefusedC2S::key,
        ByteBufCodecs.STRING_UTF8, ClientSettingRefusedC2S::reason,
        ByteBufCodecs.STRING_UTF8, ClientSettingRefusedC2S::value,
        ClientSettingRefusedC2S::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
