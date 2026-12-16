package justfatlard.pandorical.client.screen;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import justfatlard.pandorical.client.component.ButtonComponent;
import justfatlard.pandorical.client.component.PandoricalComponent;
import justfatlard.pandorical.client.component.ScrollPanelComponent;
import justfatlard.pandorical.client.component.TextInputComponent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.InputWithModifiers;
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
 * holds when it comes back.
 */
final class ComponentWidgets {
    private final Map<PandoricalComponent, AbstractWidget> widgets = new IdentityHashMap<>();
    private List<PandoricalComponent> roots = List.of();

    /** After a rebuild: the screen has dropped its old widgets, and the new tree gets new ones. */
    void reset(List<PandoricalComponent> roots) {
        widgets.clear();
        this.roots = roots;
    }

    void sync(Screen screen, Consumer<AbstractWidget> addWidget) {
        for (AbstractWidget widget : widgets.values()) widget.setVisible(false);
        for (PandoricalComponent root : roots) walk(root, 0, null, addWidget);
        followTextFocus(screen);
    }

    private void walk(PandoricalComponent component, int scrollShift, int[] clip, Consumer<AbstractWidget> addWidget) {
        if (!component.isVisible()) return;
        int drawnY = component.getY() - scrollShift;
        boolean reachable = inside(clip, component, drawnY);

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
        } else if (component instanceof TextInputComponent input && input.box() != null) {
            AbstractWidget box = widgets.computeIfAbsent(component, c -> {
                addWidget.accept(input.box());
                return input.box();
            });
            input.drawnShift(scrollShift);
            box.setVisible(reachable);
        }

        int childShift = scrollShift;
        int[] childClip = clip;
        if (component instanceof ScrollPanelComponent panel) {
            childShift = scrollShift + panel.scrollPixels();
            childClip = panel.getClipBounds();
        }
        for (PandoricalComponent child : component.getChildren()) {
            walk(child, childShift, childClip, addWidget);
        }
    }

    /**
     * A field clicked into is focused by its component, which cannot reach the screen; the
     * screen's focus follows, so whatever asks the screen what is being typed in (a controller's
     * on-screen keyboard) is told. A field clicked out of lets the screen's focus go with it.
     */
    private void followTextFocus(Screen screen) {
        GuiEventListener focused = screen.getFocused();
        for (Map.Entry<PandoricalComponent, AbstractWidget> entry : widgets.entrySet()) {
            if (!(entry.getKey() instanceof TextInputComponent)) continue;
            AbstractWidget box = entry.getValue();
            if (box.isFocused() && focused != box) screen.setFocused(box);
            else if (!box.isFocused() && focused == box) screen.setFocused(null);
        }
    }

    /** The focused button's outline and tooltip, which the mouse-only drawing cannot show. */
    void renderFocus(Screen screen, GuiGraphicsExtractor graphics) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!minecraft.getLastInputType().isKeyboard()) return;
        if (!(screen.getFocused() instanceof ButtonWidget widget) || !widget.isVisible()) return;
        int x = widget.getX() - 1, y = widget.getY() - 1, w = widget.getWidth() + 2, h = widget.getHeight() + 2;
        graphics.fill(x, y, x + w, y + 1, 0xFFFFFFFF);
        graphics.fill(x, y + h - 1, x + w, y + h, 0xFFFFFFFF);
        graphics.fill(x, y, x + 1, y + h, 0xFFFFFFFF);
        graphics.fill(x + w - 1, y, x + w, y + h, 0xFFFFFFFF);
        Component tip = widget.button.tooltip();
        if (tip != null) graphics.setTooltipForNextFrame(tip, widget.getX() + widget.getWidth(), widget.getY());
    }

    private static boolean inside(int[] clip, PandoricalComponent component, int drawnY) {
        if (clip == null) return true;
        int centerX = component.getX() + component.getWidth() / 2;
        int centerY = drawnY + component.getHeight() / 2;
        return centerX >= clip[0] && centerX < clip[2] && centerY >= clip[1] && centerY < clip[3];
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
