package justfatlard.pandorical.settings;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** A button that acts on its second press running: the first only arms it. */
final class SecondPress {
	private final Map<UUID, String> armed = new ConcurrentHashMap<>();

	/** Whether this press acts: the second running on the same thing, by the same player. */
	boolean press(UUID player, String what) {
		if (armed.remove(player, what)) return true;
		armed.put(player, what);
		return false;
	}

	boolean armed(UUID player, String what) {
		return what.equals(armed.get(player));
	}

	void forget(UUID player) {
		armed.remove(player);
	}
}
