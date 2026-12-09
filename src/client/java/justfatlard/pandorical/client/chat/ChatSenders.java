package justfatlard.pandorical.client.chat;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.util.StringDecomposer;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Who sent a chat message, and where in its text their name is.
 *
 * <p>A server normally says who sent a player's message. Many send chat as their own messages
 * instead, with no sender, or with a made-up one; then the sender is the first online player whose
 * name, tab list name or nickname stands as a whole word in the text. A name offered as a
 * suggested {@code /tell} command (the click on a name in most chat plugins) beats one in the text.
 */
final class ChatSenders {
	private ChatSenders() {}

	private static final Pattern FORMATTING = Pattern.compile("§.");

	/** Where a face goes: before the code point {@code at} of the message's text, 0 for its start. */
	record Face(UUID player, int at) {}

	/** A run of the message's text in one style, as chat draws it. */
	record Piece(Style style, String text) {}

	/**
	 * The message as chat will draw it, one style per run, formatting codes applied (or stripped,
	 * when the player has chat colours off) the way chat's own wrapping does.
	 */
	static List<Piece> flatten(Component content) {
		List<Piece> pieces = new ArrayList<>();
		boolean colors = Minecraft.getInstance().options.chatColors().get();
		content.visitUnbounded((style, text) -> {
			if (!colors) {
				String plain = ChatFormatting.stripFormatting(text);
				if (plain != null && !plain.isEmpty()) pieces.add(new Piece(style, plain));
				return Optional.empty();
			}
			StringBuilder run = new StringBuilder();
			Style[] current = {style};
			StringDecomposer.iterateFormatted(text, style, (index, at, codePoint) -> {
				if (!at.equals(current[0])) {
					if (!run.isEmpty()) pieces.add(new Piece(current[0], run.toString()));
					run.setLength(0);
					current[0] = at;
				}
				run.appendCodePoint(codePoint);
				return true;
			});
			if (!run.isEmpty()) pieces.add(new Piece(current[0], run.toString()));
			return Optional.empty();
		}, Style.EMPTY);
		return pieces;
	}

	/**
	 * The sender of a message and where their name is, or null for no face.
	 *
	 * @param given the sender the server named, or null when it named none
	 * @param heuristic whether a message without a named sender may be guessed at
	 */
	static @Nullable Face find(Component content, @Nullable UUID given, boolean heuristic, List<String> aliases) {
		ClientPacketListener connection = Minecraft.getInstance().getConnection();
		if (connection == null) return null;
		if (given == null && !heuristic) return null;

		List<Piece> pieces = flatten(content);
		// A message already carrying a face (a server's own head object) gets no second one.
		for (Piece piece : pieces) {
			if (piece.style().getFont() instanceof FontDescription.PlayerSprite) return null;
		}

		Map<String, UUID> profiles = new LinkedHashMap<>();
		Map<String, UUID> names = new LinkedHashMap<>();
		for (PlayerInfo info : candidates(connection, given)) {
			String profile = FORMATTING.matcher(info.getProfile().name()).replaceAll("");
			if (profile.isEmpty()) continue;
			profiles.put(profile, info.getProfile().id());
			names.put(profile, info.getProfile().id());
		}
		for (PlayerInfo info : candidates(connection, given)) {
			Component shown = info.getTabListDisplayName();
			if (shown == null) continue;
			String display = FORMATTING.matcher(shown.getString()).replaceAll("");
			if (display.isBlank()) continue;
			names.putIfAbsent(display, info.getProfile().id());
		}
		for (String alias : aliases) {
			String[] pair = alias(alias);
			if (pair == null) continue;
			UUID player = names.get(pair[1]);
			if (player != null) names.putIfAbsent(pair[0], player);
		}

		int at = 0;
		for (Piece piece : pieces) {
			if (piece.style().getClickEvent() instanceof ClickEvent.SuggestCommand(String command)
					&& command != null && command.startsWith("/tell ")) {
				UUID player = profiles.get(command.substring("/tell ".length()).trim());
				if (player != null) return new Face(player, at);
			}
			at += piece.text().codePointCount(0, piece.text().length());
		}

		StringBuilder text = new StringBuilder();
		for (Piece piece : pieces) text.append(piece.text());
		Face named = scan(text.toString(), names);
		if (named != null) return named;
		return given != null ? new Face(given, 0) : null;
	}

	/** The ShowcaseItem mod's shared-item message names someone other than its sender. */
	static boolean namesSomeoneElse(Component content) {
		return content.getContents() instanceof TranslatableContents translatable
			&& "showcaseitem.misc.shared_item".equals(translatable.getKey());
	}

	/** {@code "nickname -> player name"} as its two names, or null if it is not one. */
	static String @Nullable [] alias(String entry) {
		int arrow = entry.indexOf("->");
		if (arrow < 0) return null;
		String nickname = entry.substring(0, arrow).trim();
		String profile = entry.substring(arrow + 2).trim();
		if (nickname.isEmpty() || profile.isEmpty()) return null;
		return new String[] {nickname, profile};
	}

	/**
	 * EssentialsX answers {@code /realname} with "nickname is name": the nickname, when the name
	 * is an online player's and not the nickname already known for them.
	 */
	static String @Nullable [] realname(Component message) {
		ClientPacketListener connection = Minecraft.getInstance().getConnection();
		if (connection == null) return null;
		String text = message.getString();
		int space = text.indexOf(' ');
		if (space <= 0 || !text.startsWith(" is ", space)) return null;
		String nickname = FORMATTING.matcher(text.substring(0, space)).replaceAll("");
		String profile = text.substring(space + " is ".length()).trim();
		if (nickname.isEmpty() || profile.isEmpty() || profile.contains(" ") || nickname.equals(profile)) return null;
		if (connection.getPlayerInfo(profile) == null) return null;
		return new String[] {nickname, profile};
	}

	/** The players a name could be: the one the server named, or everyone online. */
	private static List<PlayerInfo> candidates(ClientPacketListener connection, @Nullable UUID given) {
		if (given != null) {
			PlayerInfo info = connection.getPlayerInfo(given);
			return info == null ? List.of() : List.of(info);
		}
		List<PlayerInfo> online = new ArrayList<>();
		for (PlayerInfo info : connection.getOnlinePlayers()) {
			// The TAB plugin's layout fills the list with fake players named |slot_1 and on.
			if (!info.getProfile().name().startsWith("|slot_")) online.add(info);
		}
		return online;
	}

	/** The first name in {@code text} standing as a whole word: "tom" is not in "custom" or "tomato". */
	private static @Nullable Face scan(String text, Map<String, UUID> names) {
		Map<Integer, List<String>> byFirst = new HashMap<>();
		for (String name : names.keySet()) byFirst.computeIfAbsent(name.codePointAt(0), c -> new ArrayList<>()).add(name);

		int[] seq = text.codePoints().toArray();
		boolean insideWord = false;
		for (int i = 0; i < seq.length; i++) {
			int c = seq[i];
			if (insideWord && isWordCharacter(c)) continue;
			for (String name : byFirst.getOrDefault(c, List.of())) {
				int[] wanted = name.codePoints().toArray();
				if (i + wanted.length > seq.length) continue;
				boolean endsAsWord = isWordCharacter(wanted[wanted.length - 1]);
				boolean followedByWord = i + wanted.length < seq.length && isWordCharacter(seq[i + wanted.length]);
				if (endsAsWord && followedByWord) continue;
				if (matchesAt(seq, i, wanted)) return new Face(names.get(name), i);
			}
			insideWord = isWordCharacter(c);
		}
		return null;
	}

	private static boolean isWordCharacter(int codePoint) {
		return Character.isLetterOrDigit(codePoint) || codePoint == '_' || Character.getNumericValue(codePoint) != -1;
	}

	private static boolean matchesAt(int[] seq, int start, int[] wanted) {
		for (int j = 0; j < wanted.length; j++) {
			if (seq[start + j] != wanted[j]) return false;
		}
		return true;
	}
}
