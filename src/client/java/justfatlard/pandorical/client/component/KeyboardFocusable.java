package justfatlard.pandorical.client.component;

import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

/**
 * A component the keyboard can focus and work, beyond the buttons and text fields every screen
 * gets: Tab and the arrow keys reach it as any widget, and while it has focus it is offered keys
 * first. A key it does not take goes on to the screen, so an arrow it has no use for at an edge
 * moves focus on, and Tab always leaves.
 */
public interface KeyboardFocusable extends PandoricalComponent {
    /** What the narrator calls it. */
    Component spokenName();

    /** How to work it, read after its name; nothing by default. */
    default void narrateUsage(NarrationElementOutput output) {}

    /** A key while it has focus: true when taken. */
    boolean focusedKeyPressed(int key, int scanCode, int modifiers);

    /** Focus by keyboard came or went. */
    default void keyboardFocus(boolean focused) {}
}
