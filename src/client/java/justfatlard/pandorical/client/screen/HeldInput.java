package justfatlard.pandorical.client.screen;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.Collections;
import java.util.EnumSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

/**
 * What a player is holding down, for a screen that is played rather than clicked: a lockpick's
 * dial, a screen that steers with the movement keys. Read here, not from fixed keys, so a player's
 * own bindings count (ZQSD as well as WASD) and so do other hands: a pad driver feeds what its
 * stick and buttons hold through {@link #feed}, and asks {@link #wanted} whether the open screen
 * reads held input at all, in which case its stick and confirm button belong here, not to moving
 * a pointer.
 *
 * <p>From the keyboard, a direction is the movement key bound to it or its arrow key, and use is
 * the jump key, Space, Enter or E.
 */
@Environment(EnvType.CLIENT)
public final class HeldInput {
	private HeldInput() {}

	public enum Hold { UP, DOWN, LEFT, RIGHT, USE }

	private static final Map<String, Set<Hold>> FED = new java.util.concurrent.ConcurrentHashMap<>();
	private static final Set<Object> READERS = Collections.newSetFromMap(new IdentityHashMap<>());

	/** A driver's whole held set, replacing what it fed last; an empty set lets go of everything it held. */
	public static void feed(String source, Set<Hold> held) {
		if (held.isEmpty()) FED.remove(source);
		else FED.put(source, EnumSet.copyOf(held));
	}

	/** Whether something on the open screen is reading held input now. */
	public static boolean wanted() {
		synchronized (READERS) {
			return !READERS.isEmpty();
		}
	}

	/** A component reading held input while it is on screen says so, and lets go when it leaves. */
	public static void reading(Object reader, boolean reading) {
		synchronized (READERS) {
			if (reading) READERS.add(reader);
			else READERS.remove(reader);
		}
	}

	/** Whether something other than the keyboard is holding this, as a pad's stick does. */
	public static boolean isFed(Hold hold) {
		for (Set<Hold> held : FED.values()) {
			if (held.contains(hold)) return true;
		}
		return false;
	}

	public static boolean isHeld(Hold hold) {
		if (isFed(hold)) return true;
		var options = Minecraft.getInstance().options;
		return switch (hold) {
			case UP -> down(options.keyUp) || InputConstants.isKeyDown(InputConstants.KEY_UP);
			case DOWN -> down(options.keyDown) || InputConstants.isKeyDown(InputConstants.KEY_DOWN);
			case LEFT -> down(options.keyLeft) || InputConstants.isKeyDown(InputConstants.KEY_LEFT);
			case RIGHT -> down(options.keyRight) || InputConstants.isKeyDown(InputConstants.KEY_RIGHT);
			case USE -> down(options.keyJump) || InputConstants.isKeyDown(InputConstants.KEY_SPACE)
				|| InputConstants.isKeyDown(InputConstants.KEY_RETURN) || InputConstants.isKeyDown(InputConstants.KEY_E);
		};
	}

	/** Whether a key press is one {@link #isHeld} counts, so a reader can claim it from the screen. */
	public static boolean counts(int key) {
		var options = Minecraft.getInstance().options;
		for (KeyMapping mapping : new KeyMapping[] {options.keyUp, options.keyDown, options.keyLeft, options.keyRight, options.keyJump}) {
			InputConstants.Key bound = KeyMappingHelper.getBoundKeyOf(mapping);
			if (bound.getType() == InputConstants.Type.KEYBOARD && bound.getValue() == key) return true;
		}
		return key == InputConstants.KEY_UP || key == InputConstants.KEY_DOWN || key == InputConstants.KEY_LEFT
			|| key == InputConstants.KEY_RIGHT || key == InputConstants.KEY_SPACE || key == InputConstants.KEY_RETURN
			|| key == InputConstants.KEY_E;
	}

	/** Movement keys are not pressed while a screen is open, so the key they are bound to is asked. */
	private static boolean down(KeyMapping mapping) {
		InputConstants.Key bound = KeyMappingHelper.getBoundKeyOf(mapping);
		return bound.getType() == InputConstants.Type.KEYBOARD && InputConstants.isKeyDown(bound.getValue());
	}
}
