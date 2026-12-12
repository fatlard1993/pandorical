package justfatlard.pandorical.protocol;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

/**
 * Every swing style the server declares, the whole table each time, in the order a client tries
 * them. A rule of a kind the client does not know is skipped.
 */
public record SwingStylesS2C(List<Rule> rules) implements CustomPacketPayload {

	public static final Type<SwingStylesS2C> TYPE =
		new Type<>(Identifier.fromNamespaceAndPath("pandorical", "swing_styles"));

	/** A stack carrying the enchantment {@code id}. */
	public static final int ENCHANTMENT = 0;
	/** An item in the item tag {@code id}. */
	public static final int ITEM_TAG = 1;

	public record Rule(int kind, Identifier id, float windUp, float snap, float landing, float cockBack) {}

	/** More than any server declares, and few enough that a bad count cannot run the client out of memory. */
	private static final int MAX_RULES = 1024;

	public static final StreamCodec<ByteBuf, SwingStylesS2C> STREAM_CODEC = StreamCodec.of(
		(buf, styles) -> {
			FriendlyByteBuf out = new FriendlyByteBuf(buf);
			out.writeVarInt(styles.rules.size());
			for (Rule rule : styles.rules) {
				out.writeVarInt(rule.kind);
				out.writeIdentifier(rule.id);
				out.writeFloat(rule.windUp);
				out.writeFloat(rule.snap);
				out.writeFloat(rule.landing);
				out.writeFloat(rule.cockBack);
			}
		},
		buf -> {
			FriendlyByteBuf in = new FriendlyByteBuf(buf);
			int count = in.readVarInt();
			if (count < 0 || count > MAX_RULES) throw new IllegalArgumentException("swing styles: " + count + " rules");
			List<Rule> rules = new ArrayList<>(count);
			for (int i = 0; i < count; i++) {
				rules.add(new Rule(in.readVarInt(), in.readIdentifier(), in.readFloat(), in.readFloat(), in.readFloat(), in.readFloat()));
			}
			return new SwingStylesS2C(List.copyOf(rules));
		});

	@Override
	public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
