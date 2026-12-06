package justfatlard.pandorical.api;

import java.util.List;

import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

/**
 * A conversation's screen: who is speaking, what they say, and the answers a player can give, one
 * button each. Shared by everything that talks to a player, a villager with a quest, an NPC, a
 * program's {@code ask}, so every conversation in the suite looks and works the same.
 *
 * <p>One dialog is open for a player at a time; opening another replaces it. Whatever opened it is
 * told which answer was chosen, or that the player walked away, exactly once.
 */
public interface DialogApi {

	/**
	 * An answer's button. {@code accent} colours it (#RRGGBB), for an answer that does something
	 * rather than says something; {@code icon} is an item id drawn on it, for one worth knowing at a
	 * glance. Either may be null.
	 */
	record Choice(String label, @Nullable String accent, @Nullable String icon) {
		public static Choice of(String label) {
			return new Choice(label, null, null);
		}
	}

	/** An item shown under the text, with what it is for: {@code "» Bring: 3x Wheat"}. */
	record Hint(String itemId, int count, String label) {}

	/** An item drawn on a button, with a count when it is more than one. */
	record Icon(String itemId, int count) {}

	/**
	 * What the screen shows. {@code pinned}, when there is one, is answer 0, above the rest so it
	 * never scrolls out of sight, with {@code pinnedIcon} on it; then {@code choices} in order. More
	 * than four choices scroll.
	 */
	record Dialog(String title, String text, @Nullable Hint hint, @Nullable Choice pinned, @Nullable Icon pinnedIcon, List<Choice> choices) {
		public Dialog {
			choices = List.copyOf(choices);
		}

		public Dialog(String title, String text, List<Choice> choices) {
			this(title, text, null, null, null, choices);
		}

		/** How many answers it offers, the pinned one counted. */
		public int answers() {
			return (this.pinned == null ? 0 : 1) + this.choices.size();
		}
	}

	/** Told once: the answer's index ({@code pinned} first, then the choices), or {@link #WALKED_AWAY}. */
	@FunctionalInterface
	interface Answer {
		void answered(ServerPlayer player, int index);
	}

	/**
	 * The player closed it, or another dialog took its place, without answering. Taken over, it is told
	 * after the new one is open, so {@link #isOpen} says whether the player is still in a conversation.
	 */
	int WALKED_AWAY = -1;

	/**
	 * Shows the dialog. A player without Pandorical's screens has it in chat instead, the text and
	 * the answers listed, and is taken to have walked away.
	 */
	void open(ServerPlayer player, Dialog dialog, Answer answer);

	/** Closes the player's dialog, if one is open, as walked away from. */
	void close(ServerPlayer player);

	/** Whether a dialog is open for the player. */
	boolean isOpen(ServerPlayer player);
}
