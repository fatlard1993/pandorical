package justfatlard.pandorical.gametest;

import justfatlard.pandorical.client.chat.ChatFaces;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.util.FormattedCharSequence;

/**
 * A player's chat message carries their face. By default it goes before their name, in a gap set
 * into the line as wide as the face; at the start of the line instead, the line is moved over for
 * it and the message wraps narrower; and the space after the face is the player's to set.
 */
public final class ChatFacesShow implements FabricClientGameTest {
	private static final String SAID = "faces in chat are on";

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, "pandorical", session -> {
			context.runOnClient(client -> client.getConnection().sendChat(SAID));
			session.waitTicks(20);
			try {
				check(context.computeOnClient(ChatFacesShow::beforeName));
				context.runOnClient(client -> offer("chat_faces_position", "line"));
				check(context.computeOnClient(ChatFacesShow::atLineStart));
				context.runOnClient(client -> offer("chat_faces_padding", "5"));
				check(context.computeOnClient(client -> ChatFaces.headWidth() == 13 ? atLineStart(client)
					: "with five pixels after the face it takes " + ChatFaces.headWidth() + " pixels, not 13"));
				if (session.full()) context.takeScreenshot("chat-faces");
			} finally {
				context.runOnClient(client -> {
					offer("chat_faces_padding", "1");
					offer("chat_faces_position", "name");
				});
			}
			System.out.println("[pandorical-test] chat faces passed");
		});
	}

	private static void check(String verdict) {
		if (verdict != null) throw new AssertionError(verdict);
	}

	private static GuiMessage tagged(Minecraft client) {
		GuiMessage message = ChatFaces.made(SAID).orElseThrow(() -> new AssertionError("the message never came back tagged with its sender"));
		if (!client.player.getUUID().equals(ChatFaces.senderOf(message))) throw new AssertionError("the message is tagged with someone else");
		return message;
	}

	/** The face's gap sits after the "<" of "<name>", as wide as a face, with the line otherwise as sent. */
	private static String beforeName(Minecraft client) {
		GuiMessage message = tagged(client);
		FormattedCharSequence line = ChatFaces.firstLineOf(message);
		if (line == null) return "chat never set a gap for the face into the message";
		int[] before = {0};
		boolean[] found = {false};
		StringBuilder ahead = new StringBuilder();
		line.accept((index, style, codePoint) -> {
			if (style.getFont() instanceof FontDescription.Resource(var id) && id.getPath().equals("chat_face_gap")) {
				found[0] = true;
				return false;
			}
			ahead.appendCodePoint(codePoint);
			return true;
		});
		if (!found[0]) return "the line carrying the face has no gap for it";
		if (!ahead.toString().equals("<")) return "the face is not before the sender's name: it follows \"" + ahead + "\"";
		int gap = client.font.width(line) - client.font.width(message.content());
		if (gap != ChatFaces.headWidth()) return "the gap is " + gap + " pixels wide, not the face's " + ChatFaces.headWidth();
		return null;
	}

	/** The first line drawn moved over by the face's width, and the message wrapped that much narrower. */
	private static String atLineStart(Minecraft client) {
		GuiMessage message = tagged(client);
		FormattedCharSequence first = ChatFaces.firstLineOf(message);
		if (first == null) return "chat never split the message into a line for the face";
		var line = new GuiMessage.Line(message, first, true);
		int plain = client.font.width(line.content());
		int drawn = client.font.width(ChatFaces.line(line, 0, 1.0F, null));
		if (drawn - plain != ChatFaces.headWidth()) return "the line moved over " + (drawn - plain) + " pixels, not the face's " + ChatFaces.headWidth();
		if (ChatFaces.wrapWidth(message, 320) != 320 - ChatFaces.headWidth()) return "the message does not wrap narrower by the face's width";
		return null;
	}

	private static void offer(String key, String value) {
		var setting = justfatlard.pandorical.client.settings.ClientSettings.INSTANCE.groupOf("pandorical").items().stream()
			.filter(item -> item.key.equals(key)).findFirst()
			.orElseThrow(() -> new AssertionError("Pandorical's client settings have no " + key));
		String refused = setting.offer(value);
		if (refused != null) throw new AssertionError(key + " refused " + value + ": " + refused);
	}
}
