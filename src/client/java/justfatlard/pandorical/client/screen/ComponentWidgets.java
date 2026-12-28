package justfatlard.pandorical.client.screen;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import justfatlard.pandorical.client.component.ButtonComponent;
import justfatlard.pandorical.client.component.KeyboardFocusable;
import justfatlard.pandorical.client.component.PandoricalComponent;
import justfatlard.pandorical.client.component.ScrollPanelComponent;
import justfatlard.pandorical.client.component.TextInputComponent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.navigation.FocusNavigationEvent;
import net.minecraft.client.gui.navigation.ScreenDirection;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;

/**
 * A screen's buttons and text fields, as widgets the game's own focus can reach.
 *
 * <p>Components are drawn by Pandorical, not built from widgets, so a screen of them had nothing
 * in {@code children()}: Tab and the arrow keys had nowhere to go, Enter nothing to press and the
 * narrator nothing to read, and a keyboard could only close it. Each button gets a stand-in widget
 * laid over the place it is drawn, which presses it through the same path a click takes; each text
 * field offers its own box, so the game focuses it, edits it after Enter as it does any box, and a
 * controller's on-screen keyboard finds it as the screen's focused text.
 *
 * <p>Kept in step every frame, since components slide into place, scroll, hide and change their
 * labels. Stand-ins are added once, in tree order, which is the order Tab walks; one whose
 * component is hidden or scrolled out of reach is hidden too, rather than removed, so the order
 * holds when it comes back. Focus moved onto one scrolled out of reach scrolls its panels until it
 * is in view, so a list is walked by keyboard to its end; see {@link #navigate}.
 */
final class ComponentWidgets {
    private final Map<PandoricalComponent, AbstractWidget> widgets = new IdentityHashMap<>();
    /** Stand-ins hidden only because their panels have them scrolled out, with those panels, innermost first. */
    private final Map<AbstractWidget, Scrolled> scrolledOut = new IdentityHashMap<>();
    private List<PandoricalComponent> roots = List.of();

    private record Scrolled(PandoricalComponent component, List<ScrollPanelComponent> panels) {}

    /** After a rebuild: the screen has dropped its old widgets, and the new tree gets new ones. */
    void reset(List<PandoricalComponent> roots) {
        widgets.clear();
        scrolledOut.clear();
        this.roots = roots;
    }

    void sync(Screen screen, Consumer<AbstractWidget> addWidget) {
        for (AbstractWidget widget : widgets.values()) widget.setVisible(false);
        scrolledOut.clear();
        for (PandoricalComponent root : roots) walk(root, 0, null, List.of(), addWidget);
        followTextFocus(screen);
    }

    private void walk(PandoricalComponent component, int scrollShift, int[] clip,
                      List<ScrollPanelComponent> panels, Consumer<AbstractWidget> addWidget) {
        if (!component.isVisible()) return;
        int drawnY = component.getY() - scrollShift;
        boolean reachable = inside(clip, component, drawnY);
        AbstractWidget stoodIn = null;

        if (component instanceof ButtonComponent button) {
            ButtonWidget widget = (ButtonWidget) widgets.computeIfAbsent(component, c -> {
                ButtonWidget made = new ButtonWidget(button);
                addWidget.accept(made);
                return made;
            });
            widget.setRectangle(button.getWidth(), button.getHeight(), button.getX(), drawnY);
            widget.active = button.isNavigable();
            widget.setVisible(reachable);
            widget.setMessage(button.spokenName());
            if (button.isNavigable()) stoodIn = widget;
        } else if (component instanceof KeyboardFocusable focusable) {
            FocusWidget widget = (FocusWidget) widgets.computeIfAbsent(component, c -> {
                FocusWidget made = new FocusWidget(focusable);
                addWidget.accept(made);
                return made;
            });
            int[] bounds = focusable.navBounds();
            widget.setRectangle(bounds[2], bounds[3], bounds[0], bounds[1] - scrollShift);
            widget.active = focusable.isNavigable();
            widget.setVisible(reachable);
            widget.setMessage(focusable.spokenName());
            if (focusable.isNavigable()) stoodIn = widget;
        } else if (component instanceof TextInputComponent input && input.box() != null) {
            AbstractWidget box = widgets.computeIfAbsent(component, c -> {
                addWidget.accept(input.box());
                return input.box();
            });
            input.drawnShift(scrollShift);
            box.setVisible(reachable);
            stoodIn = box;
        }
        if (stoodIn != null && !reachable && !panels.isEmpty()) scrolledOut.put(stoodIn, new Scrolled(component, panels));

        int childShift = scrollShift;
        int[] childClip = clip;
        List<ScrollPanelComponent> childPanels = panels;
        if (component instanceof ScrollPanelComponent panel) {
            childShift = scrollShift + panel.scrollPixels();
            childClip = panel.getClipBounds();
            childPanels = new ArrayList<>(panels.size() + 1);
            childPanels.add(panel);
            childPanels.addAll(panels);
        }
        for (PandoricalComponent child : component.getChildren()) {
            walk(child, childShift, childClip, childPanels, addWidget);
        }
    }

    /**
     * Tab or an arrow key, asked before the screen moves focus: if the move would land on a stand-in
     * scrolled out of its panel, its panels scroll it into view and focus goes there.
     *
     * <p>The game's own focus walk decides where the move goes, with the scrolled-out stand-ins shown
     * for that one question and hidden again after, so Tab keeps tree order and the arrows keep the
     * game's geometry. They are not left shown: a gamepad navigator, which moves the pointer onto
     * every widget it can see, would land outside the panel, where a click reaches nothing.
     */
    boolean navigate(Screen screen, KeyEvent event, Consumer<AbstractWidget> addWidget, Consumer<ComponentPath> changeFocus) {
        // A focused component that works the arrows itself, as a canvas's cursor does, has them first.
        if (screen.getFocused() instanceof FocusWidget focused && focused.isVisible() && focused.keyPressed(event)) return true;
        if (scrolledOut.isEmpty()) return false;
        FocusNavigationEvent move = switch (event.key()) {
            case InputConstants.KEY_TAB -> new FocusNavigationEvent.TabNavigation(!event.hasShiftDown());
            case InputConstants.KEY_LEFT -> new FocusNavigationEvent.ArrowNavigation(ScreenDirection.LEFT);
            case InputConstants.KEY_RIGHT -> new FocusNavigationEvent.ArrowNavigation(ScreenDirection.RIGHT);
            case InputConstants.KEY_UP -> new FocusNavigationEvent.ArrowNavigation(ScreenDirection.UP);
            case InputConstants.KEY_DOWN -> new FocusNavigationEvent.ArrowNavigation(ScreenDirection.DOWN);
            default -> null;
        };
        if (move == null) return false;

        scrolledOut.keySet().forEach(widget -> widget.setVisible(true));
        ComponentPath path;
        try {
            path = screen.nextFocusPath(move);
        } finally {
            scrolledOut.keySet().forEach(widget -> widget.setVisible(false));
        }
        Scrolled target = path == null ? null : scrolledOut.get(path.leafComponent());
        if (target == null) return false;

        for (ScrollPanelComponent panel : target.panels()) {
            panel.reveal(target.component().getY(), target.component().getY() + target.component().getHeight());
        }
        sync(screen, addWidget);
        if (!path.leafComponent().isFocused()) {
            ((AbstractWidget) path.leafComponent()).setVisible(true);
            changeFocus.accept(path);
        }
        return true;
    }

    /**
     * A field clicked into is focused by its component, which cannot reach the screen; the
     * screen's focus follows, so whatever asks the screen what is being typed in (a controller's
     * on-screen keyboard) is told. A field clicked out of lets the screen's focus go with it.
     */
    private void followTextFocus(Screen screen) {
        GuiEventListener focused = screen.getFocused();
        AbstractWidget clickedInto = null;
        boolean clickedOut = false;
        for (Map.Entry<PandoricalComponent, AbstractWidget> entry : widgets.entrySet()) {
            if (!(entry.getKey() instanceof TextInputComponent)) continue;
            AbstractWidget box = entry.getValue();
            if (box.isFocused() && focused != box) clickedInto = box;
            else if (!box.isFocused() && focused == box) clickedOut = true;
        }
        if (clickedInto != null) screen.setFocused(clickedInto);
        else if (clickedOut) screen.setFocused(null);
    }

    /** The focused button's outline and tooltip, which the mouse-only drawing cannot show. */
    void renderFocus(Screen screen, GuiGraphicsExtractor graphics) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!minecraft.getLastInputType().isKeyboard()) return;
        if (!(screen.getFocused() instanceof AbstractWidget widget) || !widget.isVisible()) return;
        if (!(widget instanceof ButtonWidget) && !(widget instanceof FocusWidget)) return;
        int x = widget.getX() - 1, y = widget.getY() - 1, w = widget.getWidth() + 2, h = widget.getHeight() + 2;
        graphics.fill(x, y, x + w, y + 1, 0xFFFFFFFF);
        graphics.fill(x, y + h - 1, x + w, y + h, 0xFFFFFFFF);
        graphics.fill(x, y, x + 1, y + h, 0xFFFFFFFF);
        graphics.fill(x + w - 1, y, x + w, y + h, 0xFFFFFFFF);
        Component tip = widget instanceof ButtonWidget button ? button.button.tooltip() : null;
        if (tip != null) WidgetTooltip.show(graphics, tip, widget.getX(), widget.getY(), widget.getWidth(), widget.getHeight(),
            widget.getX(), widget.getY(), true);
    }

    private static boolean inside(int[] clip, PandoricalComponent component, int drawnY) {
        if (clip == null) return true;
        int centerX = component.getX() + component.getWidth() / 2;
        int centerY = drawnY + component.getHeight() / 2;
        return centerX >= clip[0] && centerX < clip[2] && centerY >= clip[1] && centerY < clip[3];
    }

    /** Stands in for a component that works its own keys while focused; never drawn, never under the mouse. */
    private static final class FocusWidget extends AbstractWidget {
        final KeyboardFocusable component;

        FocusWidget(KeyboardFocusable component) {
            super(component.getX(), component.getY(), component.getWidth(), component.getHeight(), Component.empty());
            this.component = component;
        }

        @Override
        public boolean keyPressed(KeyEvent event) {
            return isFocused() && component.focusedKeyPressed(event.key(), event.keycode(), event.modifiers());
        }

        @Override
        public void setFocused(boolean focused) {
            boolean was = isFocused();
            super.setFocused(focused);
            if (was != focused) component.keyboardFocus(focused);
        }

        @Override
        protected void extractWidgetRenderState(GuiGraphicsExtractor graphics) {}

        @Override
        public boolean isMouseOver(double mouseX, double mouseY) {
            return false;
        }

        @Override
        public void playDownSound(SoundManager sounds) {}

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            output.add(NarratedElementType.TITLE, getMessage());
            component.narrateUsage(output);
        }
    }

    /** Stands in for one button: never drawn, pressed by Enter or Space as a click at its centre. */
    private final class ButtonWidget extends AbstractButton {
        final ButtonComponent button;

        ButtonWidget(ButtonComponent button) {
            super(button.getX(), button.getY(), button.getWidth(), button.getHeight(), Component.empty());
            this.button = button;
        }

        @Override
        public void onPress(InputWithModifiers input) {
            ScreenHelper.dispatchMouseClick(roots, getX() + getWidth() / 2.0, getY() + getHeight() / 2.0, 0);
        }

        /** The component draws itself and clicks itself; a mouse never reaches this. */
        @Override
        protected void extractContents(GuiGraphicsExtractor graphics) {}

        @Override
        public boolean isMouseOver(double mouseX, double mouseY) {
            return false;
        }

        /** A press sounds as a click on the component does, through Pandorical, and not twice. */
        @Override
        public void playDownSound(SoundManager sounds) {}

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
            Component tip = button.tooltip();
            if (tip != null && !tip.getString().equals(getMessage().getString())) {
                output.add(NarratedElementType.HINT, tip);
            }
        }
    }
}
