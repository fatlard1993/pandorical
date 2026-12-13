package justfatlard.pandorical.client.listing;

import net.minecraft.network.chat.Component;
import net.minecraft.util.ARGB;

import java.util.UUID;

/**
 * The player list on Tab: every listed player's face, and a name with no colour of its own in the
 * player's colour, the one their dot has on the locator bar. Vanilla draws faces only where the
 * server checks accounts with Mojang, which a server that dresses its players itself does not, and
 * leaves a name with no team white.
 */
public final class ListedPlayers {
	private static int faces;

	private ListedPlayers() {}

	/** The colour the locator bar gives a player with none set: one from their UUID. */
	public static int colorOf(UUID player) {
		return ARGB.setBrightness(ARGB.color(255, player.hashCode()), 0.9F) & 0xFFFFFF;
	}

	/** The name as listed, in the player's colour when no part of it has a colour of its own. */
	public static Component colored(UUID player, Component name) {
		if (colorIn(name) != null) return name;
		return name.copy().withColor(colorOf(player));
	}

	/** The first colour any part of a name has, or null. */
	public static Integer colorIn(Component name) {
		if (name.getStyle().getColor() != null) return name.getStyle().getColor().getValue();
		for (Component part : name.getSiblings()) {
			Integer color = colorIn(part);
			if (color != null) return color;
		}
		return null;
	}

	/** A face drawn in the list. */
	public static void faceDrawn() {
		faces++;
	}

	/** How many faces the list has drawn: for tests. */
	public static int faces() {
		return faces;
	}
}
