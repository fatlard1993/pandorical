package justfatlard.pandorical.client.chat;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import justfatlard.pandorical.client.api.ClientSettingsApi;
import justfatlard.pandorical.client.component.PlayerFaceComponent;
import justfatlard.pandorical.client.settings.ClientPrefs;
import justfatlard.pandorical.client.settings.ClientSettings;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ComponentRenderUtils;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.client.multiplayer.chat.GuiMessageSource;
import net.minecraft.client.multiplayer.chat.GuiMessageTag;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntFunction;

/**
 * The sender's face beside each chat message a player sent: before their name in the message, or
 * at the start of its first line, as the player chooses under Pandorical's client settings.
 *
 * <p>A message keeps its sender from the moment vanilla shows it. The server's word is taken when
 * it gives one; otherwise, and where the player allows it, the sender is guessed from the names in
 * the text ({@link ChatSenders}). The room for a face is made of blank glyphs from Pandorical's
 * own gap font, so chat wraps, clicks and hovers around it exactly as it draws; the stored message
 * is never changed, so the chat log and copied text stay as the server sent them.
 *
 * <p>A server that ships a resource pack with {@code assets/chat_heads/disable} (the Chat Heads
 * mod's opt-out, which servers already use) gets no faces.
 */
public final class ChatFaces {
	private ChatFaces() {}

	private static final Gson GSON = new Gson();
	private static final int FACE = 8;

	private static final Pref<Boolean> ON = Pref.bool("chat_faces", true);
	private static final Pref<String> POSITION = Pref.string("chat_faces_position", "name");
	private static final Pref<Boolean> OFFSET = Pref.bool("chat_faces_offset", true);
	private static final Pref<Integer> PADDING = Pref.integer("chat_faces_padding", 1);
	private static final Pref<Boolean> SHADOW = Pref.bool("chat_faces_shadow", true);
	private static final Pref<Integer> DEPTH = Pref.integer("chat_faces_depth", 0);
	private static final Pref<String> DETECTION = Pref.string("chat_faces_detection", "both");
	private static final Pref<Boolean> SMART = Pref.bool("chat_faces_smart", true);
	private static final Pref<Boolean> SYSTEM = Pref.bool("chat_faces_system", true);
	private static final Pref<List<String>> ALIASES = Pref.strings("chat_faces_aliases");
	private static final Pref<Boolean> LEARN = Pref.bool("chat_faces_learn_aliases", true);
	private static final Pref<Boolean> SUGGESTIONS = Pref.bool("chat_faces_suggestions", true);

	/** Blank glyphs one, two, four, eight, sixteen and thirty-two pixels wide: assets/pandorical/font/chat_face_gap.json. */
	private static final FontDescription GAP_FONT = new FontDescription.Resource(Identifier.fromNamespaceAndPath("pandorical", "chat_face_gap"));
	private static final Style GAP = Style.EMPTY.withFont(GAP_FONT);
	private static final Identifier SERVER_OPT_OUT = Identifier.fromNamespaceAndPath("chat_heads", "disable");

	/** The player whose message vanilla is showing now, between hearing it and adding it to chat. */
	private static @Nullable UUID showing;
	/** Whether this server has named the sender of any message since joining. */
	private static boolean serverNamesSenders;

	private static final Map<GuiMessage, ChatSenders.Face> faces = Collections.synchronizedMap(new WeakHashMap<>());
	private static final Map<GuiMessage, FormattedCharSequence> faceLines = Collections.synchronizedMap(new WeakHashMap<>());

	public static void register() {
		takeChatHeadsSettings();
		ClientSettingsApi.Group group = ClientSettings.INSTANCE.group("pandorical", "Pandorical")
			.toggle(ON.key, "Faces in chat", "The sender's face beside each message a player sends", ON::get, relaid(ON::set))
			.defaultsTo(true);

		Map<String, String> positions = new LinkedHashMap<>();
		positions.put("name", "Before the sender's name");
		positions.put("line", "At the start of the line");
		Map<String, String> detections = new LinkedHashMap<>();
		detections.put("both", "Server's word, then the text");
		detections.put("uuid", "Only the server's word");
		detections.put("text", "Only the text");

		group.section("Faces in chat", "Where faces go, how they look, and how chat works out who sent a message", true)
			.choice(POSITION.key, "Where the face goes", "Before the name finds the sender's name in the message", positions, POSITION::get, relaid(POSITION::set))
			.defaultsTo("name").enabledWhen(ON::get)
			.toggle(OFFSET.key, "Line up other text", "Every other line moves over to match the lines with a face", OFFSET::get, relaid(OFFSET::set))
			.defaultsTo(true).enabledWhen(() -> ON.get() && POSITION.get().equals("line"))
			.number(PADDING.key, "Space after the face", "Pixels between the face and the text; 1 leaves room for the shadow", 0, 16, 1, PADDING::get, relaid(PADDING::set))
			.defaultsTo(1).enabledWhen(ON::get)
			.toggle(SHADOW.key, "Shadow", "A dark copy behind the face, as chat text has", SHADOW::get, SHADOW::set)
			.defaultsTo(true).enabledWhen(ON::get)
			.number(DEPTH.key, "Raised hat layer", "Percent; draws the hat layer a little larger so the face looks less flat", 0, 100, 1, DEPTH::get, relaid(DEPTH::set))
			.defaultsTo(0).enabledWhen(ON::get)
			.choice(DETECTION.key, "Finding the sender", "Servers usually say who sent a message; many don't, or name someone made up, and then the sender is guessed from the player names in the text", detections, DETECTION::get, DETECTION::set)
			.defaultsTo("both").enabledWhen(ON::get)
			.toggle(SMART.key, "Stop guessing once the server says", "On a server that has said who sent a message, messages it sends without a sender get no face", SMART::get, SMART::set)
			.defaultsTo(true).enabledWhen(() -> ON.get() && DETECTION.get().equals("both"))
			.toggle(SYSTEM.key, "Faces on server messages", "Guess a sender for messages the server sends as its own; many chat plugins send every player's chat that way", SYSTEM::get, SYSTEM::set)
			.defaultsTo(true).enabledWhen(() -> ON.get() && !DETECTION.get().equals("uuid"))
			.strings(ALIASES.key, "Nicknames", "For servers whose nicknames can't be matched to a player: each written as nickname -> player name", 64, ALIASES::get, ALIASES::set)
			.defaultsTo(List.of()).enabledWhen(ON::get)
			.<List<String>>check(entries -> entries.stream().allMatch(entry -> ChatSenders.alias(entry) != null)
				? null : "Write each as nickname -> player name")
			.toggle(LEARN.key, "Learn nicknames from /realname", "Adds a nickname whenever an EssentialsX server answers /realname", LEARN::get, LEARN::set)
			.defaultsTo(true).enabledWhen(ON::get)
			.toggle(SUGGESTIONS.key, "Faces in name suggestions", "Beside each online player's name in the command suggestions list", SUGGESTIONS::get, SUGGESTIONS::set)
			.defaultsTo(true).enabledWhen(ON::get);

		ClientPlayConnectionEvents.INIT.register((handler, client) -> serverNamesSenders = false);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			serverNamesSenders = false;
			showing = null;
		});
	}

	/** A setter that lays chat out again afterwards, for settings that change where text sits. */
	private static <T> Consumer<T> relaid(Consumer<T> set) {
		return value -> {
			set.accept(value);
			Minecraft minecraft = Minecraft.getInstance();
			if (minecraft.gui != null) minecraft.gui.hud.getChat().rescaleChat();
		};
	}

	public static boolean active() {
		return ON.get();
	}

	private static boolean beforeLine() {
		return POSITION.get().equals("line");
	}

	/** Pixels a face takes in a line: itself, the larger hat when raised, and the space after it. */
	public static int headWidth() {
		return FACE + PADDING.get() + Math.round(2 * DEPTH.get() / 100.0F);
	}

	public static void showing(@Nullable GameProfile sender) {
		showing = sender == null ? null : sender.id();
	}

	/** For each message chat makes: whose it is, if a player sent it or can be seen to have. */
	public static GuiMessage made(GuiMessage message) {
		if (message.source() == GuiMessageSource.SYSTEM_CLIENT) return message;
		if (message.source() == GuiMessageSource.SYSTEM_SERVER && !SYSTEM.get()) return message;
		try {
			if (LEARN.get()) learn(message);
			ChatSenders.Face face = decide(message);
			if (face != null) faces.put(message, face);
		} catch (RuntimeException e) {
			// A message chat cannot read the sender of is still shown, only without a face.
			justfatlard.pandorical.Pandorical.LOGGER.debug("[pandorical] could not work out who sent a chat message", e);
		}
		return message;
	}

	private static ChatSenders.@Nullable Face decide(GuiMessage message) {
		if (serverOptedOut()) return null;
		UUID given = showing;
		String detection = DETECTION.get();
		boolean heuristic;
		if (detection.equals("text") || ChatSenders.namesSomeoneElse(message.content())) {
			given = null;
			heuristic = true;
		} else if (given != null) {
			serverNamesSenders = true;
			heuristic = false;
		} else {
			heuristic = !detection.equals("uuid") && !(serverNamesSenders && SMART.get());
		}
		return ChatSenders.find(message.content(), given, heuristic, ALIASES.get());
	}

	private static boolean serverOptedOut() {
		return Minecraft.getInstance().getResourceManager().getResource(SERVER_OPT_OUT).isPresent();
	}

	private static void learn(GuiMessage message) {
		String[] pair = ChatSenders.realname(message.content());
		if (pair == null) return;
		List<String> aliases = new ArrayList<>(ALIASES.get());
		aliases.removeIf(entry -> {
			String[] known = ChatSenders.alias(entry);
			return known != null && known[0].equals(pair[0]);
		});
		aliases.add(pair[0] + " -> " + pair[1]);
		ALIASES.set(List.copyOf(aliases));
	}

	/** The newest message with a sender whose text contains {@code text}, for tests. */
	public static Optional<GuiMessage> made(String text) {
		synchronized (faces) {
			return faces.keySet().stream().filter(m -> m.content().getString().contains(text))
				.max(Comparator.comparingInt(GuiMessage::addedTime));
		}
	}

	public static @Nullable UUID senderOf(GuiMessage message) {
		if (!active()) return null;
		ChatSenders.Face face = faces.get(message);
		return face == null ? null : face.player();
	}

	/** How wide chat wraps this message: narrower when its lines start with a face or line up with those that do. */
	public static int wrapWidth(GuiMessage message, int width) {
		if (!active() || !beforeLine()) return width;
		return senderOf(message) != null || OFFSET.get() ? Math.max(1, width - headWidth()) : width;
	}

	/** The line of a message that carries the face; null for a message without one. */
	public static @Nullable FormattedCharSequence firstLineOf(GuiMessage message) {
		return faceLines.get(message);
	}

	/**
	 * Chat's split of a message into the lines it draws. With faces at the start of the line it is
	 * vanilla's, narrower; with faces before the name, the gap for the face is set into the text
	 * in front of the name first, so the line wraps around it as around any word.
	 */
	public static List<FormattedCharSequence> split(GuiMessage message, Font font, int width, IntFunction<List<FormattedCharSequence>> vanilla) {
		faceLines.remove(message);
		if (!active()) return vanilla.apply(width);
		ChatSenders.Face face = faces.get(message);
		if (beforeLine()) {
			List<FormattedCharSequence> lines = vanilla.apply(wrapWidth(message, width));
			if (face != null && !lines.isEmpty()) faceLines.put(message, lines.get(0));
			return lines;
		}
		if (face == null) return vanilla.apply(width);

		int room = width;
		GuiMessageTag tag = message.tag();
		if (tag != null && tag.icon() != null) room -= tag.icon().width + 4 + 2;
		List<ChatSenders.Piece> pieces = ChatSenders.flatten(message.content());
		int length = 0;
		for (ChatSenders.Piece piece : pieces) length += piece.text().codePointCount(0, piece.text().length());
		int at = face.at() <= length ? face.at() : 0;

		List<FormattedText> parts = new ArrayList<>();
		boolean placed = false;
		for (ChatSenders.Piece piece : pieces) {
			String text = piece.text();
			int count = text.codePointCount(0, text.length());
			if (!placed && at < count) {
				int split = text.offsetByCodePoints(0, at);
				if (split > 0) parts.add(FormattedText.of(text.substring(0, split), piece.style()));
				parts.add(FormattedText.of(gap(headWidth()), gapStyle(piece.style())));
				parts.add(FormattedText.of(text.substring(split), piece.style()));
				placed = true;
			} else {
				parts.add(FormattedText.of(text, piece.style()));
				if (!placed) at -= count;
			}
		}
		if (!placed) parts.add(FormattedText.of(gap(headWidth()), GAP));

		List<FormattedCharSequence> lines = ComponentRenderUtils.wrapComponents(FormattedText.composite(parts), Math.max(1, room), font);
		for (FormattedCharSequence line : lines) {
			if (hasGap(line)) {
				faceLines.put(message, line);
				break;
			}
		}
		return lines;
	}

	/**
	 * One line about to be drawn, or measured for clicks when {@code graphics} is null: at the start
	 * of the line, moved over for a face, with the face drawn into the room on the line that carries
	 * it; before the name, as split, with the face drawn into its gap.
	 */
	public static FormattedCharSequence line(GuiMessage.Line line, int y, float opacity, @Nullable GuiGraphicsExtractor graphics) {
		if (!active()) return line.content();
		ChatSenders.Face face = faces.get(line.parent());
		boolean carries = face != null && faceLines.get(line.parent()) == line.content();
		if (beforeLine()) {
			if (!carries && !OFFSET.get()) return line.content();
			if (carries && graphics != null) drawChatFace(graphics, face.player(), 0, y, opacity);
			return FormattedCharSequence.composite(FormattedCharSequence.forward(gap(headWidth()), GAP), line.content());
		}
		if (carries && graphics != null) {
			FormattedCharSequence content = line.content();
			FormattedCharSequence before = sink -> {
				content.accept((index, style, codePoint) -> !isGap(style) && sink.accept(index, style, codePoint));
				return true;
			};
			drawChatFace(graphics, face.player(), Minecraft.getInstance().font.width(before), y, opacity);
		}
		return line.content();
	}

	/** Where chat draws a line's tag icon: past the room for a face when the line was moved over for one. */
	public static int tagIconLeft(GuiMessage.Line line, int left) {
		if (!active() || !beforeLine()) return left;
		boolean carries = faces.get(line.parent()) != null && faceLines.get(line.parent()) == line.content();
		return carries || OFFSET.get() ? left + headWidth() : left;
	}

	/** How far right the command suggestions list must move to leave room for a face left of it. */
	public static int suggestionRoom(List<com.mojang.brigadier.suggestion.Suggestion> suggestions, int left) {
		int needed = 3 + FACE + 3 - left;
		if (!active() || !SUGGESTIONS.get() || needed <= 0) return 0;
		var connection = Minecraft.getInstance().getConnection();
		if (connection == null) return 0;
		for (var suggestion : suggestions) {
			if (connection.getPlayerInfo(suggestion.getText()) != null) return needed;
		}
		return 0;
	}

	/** The online player a command suggestion names, when their face should go beside it. */
	public static @Nullable UUID suggestedPlayer(String suggestion) {
		if (!active() || !SUGGESTIONS.get()) return null;
		var connection = Minecraft.getInstance().getConnection();
		PlayerInfo info = connection == null ? null : connection.getPlayerInfo(suggestion);
		return info == null ? null : info.getProfile().id();
	}

	/** The left edge of a suggestion row widened to take in a face. */
	public static int suggestionLeft(int left) {
		return left - FACE - 3;
	}

	/** The face beside a suggestion row whose background starts at {@code left, top}. */
	public static void drawSuggestionFace(GuiGraphicsExtractor graphics, UUID player, int left, int top) {
		drawFace(graphics, player, left - FACE - 1, top + 2, 1.0F, false);
	}

	/** A face in a chat line whose text starts at {@code y}; without a shadow it sits a pixel lower, centred in the line. */
	private static void drawChatFace(GuiGraphicsExtractor graphics, UUID player, int x, int y, float opacity) {
		boolean shadow = SHADOW.get();
		drawFace(graphics, player, x, shadow ? y : y + 1, opacity, shadow);
	}

	private static void drawFace(GuiGraphicsExtractor graphics, UUID player, int x, int y, float opacity, boolean shadow) {
		Minecraft minecraft = Minecraft.getInstance();
		Identifier texture = PlayerFaceComponent.skinOf(minecraft, player).body().texturePath();
		PlayerInfo info = minecraft.getConnection() == null ? null : minecraft.getConnection().getPlayerInfo(player);
		boolean hat = info == null || info.showHat();
		boolean flip = minecraft.level != null && minecraft.level.getPlayerByUUID(player) instanceof Player seen
			&& AvatarRenderer.isPlayerUpsideDown(seen);
		float raised = DEPTH.get() / 100.0F;
		int color = ARGB.white(opacity);
		if (shadow) layers(graphics, texture, x + raised + 1, y + 1, hat, flip, raised, ARGB.scaleRGB(color, 0.25F));
		layers(graphics, texture, x + raised, y, hat, flip, raised, color);
	}

	/** The face and, larger by a quarter of {@code raised} about its middle, the hat over it. */
	private static void layers(GuiGraphicsExtractor graphics, Identifier texture, float x, float y, boolean hat, boolean flip, float raised, int color) {
		var pose = graphics.pose();
		pose.pushMatrix();
		pose.translate(x, y);
		int v = 8 + (flip ? 8 : 0);
		int height = flip ? -8 : 8;
		graphics.blit(RenderPipelines.GUI_TEXTURED, texture, 0, 0, 8.0F, v, FACE, FACE, 8, height, 64, 64, color);
		if (hat) {
			if (raised > 0) pose.scaleAround(1.0F + raised * 0.25F, FACE / 2.0F, FACE / 2.0F);
			graphics.blit(RenderPipelines.GUI_TEXTURED, texture, 0, 0, 40.0F, v, FACE, FACE, 8, height, 64, 64, color);
		}
		pose.popMatrix();
	}

	/** Blank glyphs adding up to {@code width} pixels. */
	private static String gap(int width) {
		StringBuilder glyphs = new StringBuilder();
		for (int bit = 5; bit >= 0; bit--) {
			while (width >= (1 << bit)) {
				glyphs.append((char) (0xE000 + bit));
				width -= 1 << bit;
			}
		}
		return glyphs.toString();
	}

	/** The gap takes the name's hover and click, but nothing that would draw over it or widen it. */
	private static Style gapStyle(Style around) {
		return around.withFont(GAP_FONT).withBold(false).withItalic(false).withUnderlined(false)
			.withStrikethrough(false).withObfuscated(false);
	}

	private static boolean isGap(Style style) {
		return GAP_FONT.equals(style.getFont());
	}

	private static boolean hasGap(FormattedCharSequence line) {
		boolean[] found = {false};
		line.accept((index, style, codePoint) -> {
			if (isGap(style)) found[0] = true;
			return !found[0];
		});
		return found[0];
	}

	/**
	 * A player moving over from Chat Heads keeps the faces they had set up: its config is read
	 * once, into these settings, the first time Pandorical finds it. Every value is read before any
	 * is kept, so a file that will not read leaves the defaults whole.
	 */
	private static void takeChatHeadsSettings() {
		if (ClientPrefs.getBoolean("chat_faces_taken", false)) return;
		Path file = FabricLoader.getInstance().getConfigDir().resolve("chat_heads.json5");
		if (!Files.exists(file)) return;
		try (Reader reader = Files.newBufferedReader(file)) {
			JsonObject config = JsonParser.parseReader(reader).getAsJsonObject();
			List<Runnable> taken = new ArrayList<>();
			take(taken, config, "renderPosition", JsonElement::getAsString,
				position -> POSITION.set(position.equals("BEFORE_LINE") ? "line" : "name"));
			take(taken, config, "offsetNonPlayerText", JsonElement::getAsBoolean, OFFSET::set);
			take(taken, config, "rightPadding", JsonElement::getAsInt, padding -> PADDING.set(Math.clamp(padding, 0, 16)));
			take(taken, config, "drawShadow", JsonElement::getAsBoolean, SHADOW::set);
			take(taken, config, "threeDeeNess", JsonElement::getAsFloat, depth -> DEPTH.set(Math.clamp(Math.round(depth * 100), 0, 100)));
			take(taken, config, "senderDetection", JsonElement::getAsString, detection -> DETECTION.set(switch (detection) {
				case "UUID_ONLY" -> "uuid";
				case "HEURISTIC_ONLY" -> "text";
				default -> "both";
			}));
			take(taken, config, "smartHeuristics", JsonElement::getAsBoolean, SMART::set);
			take(taken, config, "handleSystemMessages", JsonElement::getAsBoolean, SYSTEM::set);
			take(taken, config, "detectNameAliases", JsonElement::getAsBoolean, LEARN::set);
			if (config.get("nameAliases") instanceof JsonObject aliases) {
				List<String> entries = new ArrayList<>();
				for (Map.Entry<String, JsonElement> alias : aliases.entrySet()) {
					if (!alias.getValue().isJsonPrimitive()) continue;
					String entry = alias.getKey().trim() + " -> " + alias.getValue().getAsString().trim();
					if (ChatSenders.alias(entry) != null && entry.length() <= 64) entries.add(entry);
				}
				taken.add(() -> ALIASES.set(List.copyOf(entries)));
			}
			taken.forEach(Runnable::run);
			justfatlard.pandorical.Pandorical.LOGGER.info("[pandorical] faces in chat took their settings from {}", file.getFileName());
		} catch (IOException | RuntimeException e) {
			justfatlard.pandorical.Pandorical.LOGGER.warn("[pandorical] could not read {}; faces in chat keep their own defaults", file.getFileName(), e);
		}
		ClientPrefs.set("chat_faces_taken", true);
	}

	/** Read now, kept later: a value of the wrong type throws here, before anything is kept. */
	private static <T> void take(List<Runnable> taken, JsonObject config, String name, Function<JsonElement, T> read, Consumer<T> into) {
		JsonElement value = config.get(name);
		if (value == null || !value.isJsonPrimitive()) return;
		T read_ = read.apply(value);
		taken.add(() -> into.accept(read_));
	}

	/** One stored setting, read from the preferences file once and kept, since chat asks every frame. */
	private static final class Pref<T> {
		final String key;
		final T fallback;
		private final Function<String, T> parse;
		private final Function<T, String> format;
		private T value;

		private Pref(String key, T fallback, Function<String, T> parse, Function<T, String> format) {
			this.key = key;
			this.fallback = fallback;
			this.parse = parse;
			this.format = format;
		}

		static Pref<Boolean> bool(String key, boolean fallback) {
			return new Pref<>(key, fallback, Boolean::parseBoolean, String::valueOf);
		}

		static Pref<String> string(String key, String fallback) {
			return new Pref<>(key, fallback, text -> text, text -> text);
		}

		static Pref<Integer> integer(String key, int fallback) {
			return new Pref<>(key, fallback, Integer::parseInt, String::valueOf);
		}

		static Pref<List<String>> strings(String key) {
			return new Pref<>(key, List.of(), text -> {
				String[] read = GSON.fromJson(text, String[].class);
				return read == null ? List.of() : List.of(read);
			}, GSON::toJson);
		}

		T get() {
			if (value == null) {
				try {
					value = parse.apply(ClientPrefs.get(key, format.apply(fallback)));
				} catch (RuntimeException e) {
					value = fallback;
				}
			}
			return value;
		}

		void set(T next) {
			value = next;
			ClientPrefs.set(key, format.apply(next));
		}
	}
}
