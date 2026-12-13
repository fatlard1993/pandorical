package justfatlard.pandorical.protocol;

import io.netty.buffer.ByteBuf;
import io.netty.handler.codec.DecoderException;
import io.netty.handler.codec.EncoderException;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public record OpenScreenS2C(
    String screenId,
    String screenType,
    int width,
    int height,
    boolean pauseGame,
    String title,
    List<ComponentDef> components,
    Optional<ContainerDef> container,
    Optional<String> recipeStation,
    boolean hushOtherSounds
) implements CustomPacketPayload {

    /**
     * Not hushing. {@code hushOtherSounds} never goes on the wire: a client from before it would
     * be disconnected by a field it does not read, so the server sends it as its own
     * {@link HushScreenS2C} to a client that can take one. Always false where a client decoded it.
     */
    public OpenScreenS2C(String screenId, String screenType, int width, int height,
            boolean pauseGame, String title, List<ComponentDef> components,
            Optional<ContainerDef> container, Optional<String> recipeStation) {
        this(screenId, screenType, width, height, pauseGame, title, components, container,
            recipeStation, false);
    }

    /**
     * No recipe station. {@code recipeStation} is a recipe book category id, resolved on the
     * client; a client that does not know it shows nothing.
     */
    public OpenScreenS2C(String screenId, String screenType, int width, int height,
            boolean pauseGame, String title, List<ComponentDef> components,
            Optional<ContainerDef> container) {
        this(screenId, screenType, width, height, pauseGame, title, components, container,
            Optional.empty(), false);
    }
    public static final Type<OpenScreenS2C> TYPE =
        new Type<>(Identifier.fromNamespaceAndPath("pandorical", "open_screen"));

    /** Matches ComponentDef.MAX_CHILDREN: a screen root is not more permissive than a node. */
    private static final int MAX_ROOT_COMPONENTS = 1024;

    /** Why a client would refuse this screen, naming what is over, or null: see {@link ComponentDef#refusal}. */
    public String refusal() {
        if (components.size() > MAX_ROOT_COMPONENTS)
            return "it has " + components.size() + " components at its root, more than " + MAX_ROOT_COMPONENTS;
        for (ComponentDef component : components) {
            String refused = ComponentDef.refusal(component);
            if (refused != null) return refused;
        }
        return null;
    }

    public static final StreamCodec<ByteBuf, OpenScreenS2C> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public OpenScreenS2C decode(ByteBuf buf) {
            String screenId = ByteBufCodecs.STRING_UTF8.decode(buf);
            String screenType = ByteBufCodecs.STRING_UTF8.decode(buf);
            int width = ByteBufCodecs.VAR_INT.decode(buf);
            int height = ByteBufCodecs.VAR_INT.decode(buf);
            boolean pauseGame = ByteBufCodecs.BOOL.decode(buf);
            String title = ByteBufCodecs.STRING_UTF8.decode(buf);
            int compCount = ByteBufCodecs.VAR_INT.decode(buf);
            if (compCount < 0 || compCount > MAX_ROOT_COMPONENTS) {
                throw new DecoderException(
                    "OpenScreenS2C component count " + compCount + " exceeds " + MAX_ROOT_COMPONENTS);
            }
            List<ComponentDef> components = new ArrayList<>();
            for (int i = 0; i < compCount; i++) {
                components.add(ComponentDef.STREAM_CODEC.decode(buf));
            }
            boolean hasContainer = ByteBufCodecs.BOOL.decode(buf);
            Optional<ContainerDef> container = hasContainer
                ? Optional.of(ContainerDef.STREAM_CODEC.decode(buf))
                : Optional.empty();

            Optional<String> recipeStation = ByteBufCodecs.BOOL.decode(buf)
                ? Optional.of(ByteBufCodecs.STRING_UTF8.decode(buf))
                : Optional.empty();
            return new OpenScreenS2C(screenId, screenType, width, height, pauseGame, title,
                components, container, recipeStation);
        }

        @Override
        public void encode(ByteBuf buf, OpenScreenS2C payload) {
            ByteBufCodecs.STRING_UTF8.encode(buf, payload.screenId());
            ByteBufCodecs.STRING_UTF8.encode(buf, payload.screenType());
            ByteBufCodecs.VAR_INT.encode(buf, payload.width());
            ByteBufCodecs.VAR_INT.encode(buf, payload.height());
            ByteBufCodecs.BOOL.encode(buf, payload.pauseGame());
            ByteBufCodecs.STRING_UTF8.encode(buf, payload.title());
            if (payload.components().size() > MAX_ROOT_COMPONENTS) {
                throw new EncoderException("A client would refuse this screen: " + payload.refusal());
            }
            ByteBufCodecs.VAR_INT.encode(buf, payload.components().size());
            for (ComponentDef comp : payload.components()) {
                ComponentDef.STREAM_CODEC.encode(buf, comp);
            }
            ByteBufCodecs.BOOL.encode(buf, payload.container().isPresent());
            payload.container().ifPresent(c -> ContainerDef.STREAM_CODEC.encode(buf, c));

            ByteBufCodecs.BOOL.encode(buf, payload.recipeStation().isPresent());
            payload.recipeStation().ifPresent(id -> ByteBufCodecs.STRING_UTF8.encode(buf, id));
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
