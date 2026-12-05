package justfatlard.pandorical.protocol;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.List;

/**
 * {@link ClientSettingsC2S} with every setting's attributes, and the kinds that need them. Sent
 * instead of it to a server that registered this channel; an older server gets the old packet
 * with the kinds it knows and nothing else, rather than a kind it would draw as something wrong.
 */
public record ClientSettings2C2S(List<ClientSettingsC2S.Mod> mods) implements CustomPacketPayload {
    public static final Type<ClientSettings2C2S> TYPE =
        new Type<>(Identifier.fromNamespaceAndPath("pandorical", "client_settings_2"));

    public static final StreamCodec<ByteBuf, ClientSettings2C2S> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public ClientSettings2C2S decode(ByteBuf buf) {
            return new ClientSettings2C2S(ClientSettingsC2S.Mod.V2_CODEC.apply(ByteBufCodecs.list()).decode(buf));
        }

        @Override
        public void encode(ByteBuf buf, ClientSettings2C2S value) {
            ClientSettingsC2S.Mod.V2_CODEC.apply(ByteBufCodecs.list()).encode(buf, value.mods());
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
