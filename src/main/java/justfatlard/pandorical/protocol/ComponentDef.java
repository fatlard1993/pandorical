package justfatlard.pandorical.protocol;

import io.netty.buffer.ByteBuf;
import io.netty.handler.codec.DecoderException;
import io.netty.handler.codec.EncoderException;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public record ComponentDef(
    String id,
    String type,
    int x,
    int y,
    int width,
    int height,
    Map<String, String> props,
    List<ComponentDef> children
) {
    private static final StreamCodec<ByteBuf, Map<String, String>> STRING_MAP_CODEC =
        ByteBufCodecs.map(
            HashMap::new,
            ByteBufCodecs.STRING_UTF8,
            ByteBufCodecs.STRING_UTF8
        );

    private static final int MAX_DEPTH = 32;
    private static final int MAX_CHILDREN = 1024;
    private static final int MAX_PROPS = 64;

    /**
     * Why a client would refuse this tree as it decodes it, naming the component, or null when it
     * would not. A client that refuses a packet is disconnected, so a tree is checked against this
     * before it is sent, and the encoder holds itself to it too.
     */
    public static String refusal(ComponentDef def) {
        return refusal(def, 0);
    }

    private static String refusal(ComponentDef def, int depth) {
        String here = refusalHere(def, depth);
        if (here != null) return here;
        for (ComponentDef child : def.children()) {
            String below = refusal(child, depth + 1);
            if (below != null) return below;
        }
        return null;
    }

    private static String refusalHere(ComponentDef def, int depth) {
        if (depth > MAX_DEPTH) return "'" + def.id() + "' is nested deeper than " + MAX_DEPTH;
        if (def.props().size() > MAX_PROPS)
            return "'" + def.id() + "' has " + def.props().size() + " props, more than " + MAX_PROPS;
        if (def.children().size() > MAX_CHILDREN)
            return "'" + def.id() + "' has " + def.children().size() + " children, more than " + MAX_CHILDREN;
        return null;
    }

    public static final StreamCodec<ByteBuf, ComponentDef> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public ComponentDef decode(ByteBuf buf) {
            return decodeWithDepth(buf, 0);
        }

        private ComponentDef decodeWithDepth(ByteBuf buf, int depth) {
            if (depth > MAX_DEPTH) {
                throw new DecoderException(
                    "ComponentDef tree exceeds max depth of " + MAX_DEPTH);
            }
            String id = ByteBufCodecs.STRING_UTF8.decode(buf);
            String type = ByteBufCodecs.STRING_UTF8.decode(buf);
            int x = ByteBufCodecs.VAR_INT.decode(buf);
            int y = ByteBufCodecs.VAR_INT.decode(buf);
            int width = ByteBufCodecs.VAR_INT.decode(buf);
            int height = ByteBufCodecs.VAR_INT.decode(buf);
            Map<String, String> props = STRING_MAP_CODEC.decode(buf);
            if (props.size() > MAX_PROPS) {
                throw new DecoderException(
                    "ComponentDef has " + props.size() + " props, max is " + MAX_PROPS);
            }
            int childCount = ByteBufCodecs.VAR_INT.decode(buf);
            if (childCount < 0 || childCount > MAX_CHILDREN) {
                throw new DecoderException(
                    "ComponentDef has " + childCount + " children, max is " + MAX_CHILDREN);
            }
            List<ComponentDef> children = new ArrayList<>(childCount);
            for (int i = 0; i < childCount; i++) {
                children.add(decodeWithDepth(buf, depth + 1));
            }
            return new ComponentDef(id, type, x, y, width, height, props, children);
        }

        @Override
        public void encode(ByteBuf buf, ComponentDef def) {
            encodeWithDepth(buf, def, 0);
        }

        private void encodeWithDepth(ByteBuf buf, ComponentDef def, int depth) {
            String refused = refusalHere(def, depth);
            if (refused != null) throw new EncoderException("A client would refuse this component tree: " + refused);
            ByteBufCodecs.STRING_UTF8.encode(buf, def.id());
            ByteBufCodecs.STRING_UTF8.encode(buf, def.type());
            ByteBufCodecs.VAR_INT.encode(buf, def.x());
            ByteBufCodecs.VAR_INT.encode(buf, def.y());
            ByteBufCodecs.VAR_INT.encode(buf, def.width());
            ByteBufCodecs.VAR_INT.encode(buf, def.height());
            STRING_MAP_CODEC.encode(buf, def.props());
            ByteBufCodecs.VAR_INT.encode(buf, def.children().size());
            for (ComponentDef child : def.children()) {
                encodeWithDepth(buf, child, depth + 1);
            }
        }
    };
}
