package justfatlard.pandorical.client.component;

import com.mojang.blaze3d.platform.InputConstants;
import justfatlard.pandorical.protocol.ComponentDef;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

import java.util.Map;

/** A vanilla EditBox that sends {@code {"text": ...}} on every change. */
public class TextInputComponent extends AbstractComponent {
    private EditBox editBox;
    /** How far the scroll panels it sits in have moved it up the screen. */
    private int drawnShift;

    @Override
    public void init(ComponentDef def, ComponentContext context) {
        super.init(def, context);

        int maxLength = parseInt("max_length", 256);
        String placeholder = props.get("placeholder_key") != null
            ? Component.translatable(props.get("placeholder_key")).getString()
            : parseString("placeholder", "");

        editBox = new EditBox(context.font(), x, y, width, height,
            Component.literal(placeholder));
        editBox.setMaxLength(maxLength);
        editBox.setEditable(parseBool("editable", true));

        String initialValue = parseString("value", "");
        if (!initialValue.isEmpty()) {
            editBox.setValue(initialValue);
        }

        editBox.setResponder(text -> {
            if (context.sendAction() != null) {
                context.sendAction().accept(id, Map.of("text", text));
            }
        });
        if (parseBool("focused", false)) {
            editBox.setFocused(true);
        }
    }

    @Override
    public void updateProps(Map<String, String> changedProps) {
        super.updateProps(changedProps);
        if (editBox != null) {
            if (changedProps.containsKey("value")) {
                editBox.setValue(changedProps.get("value"));
            }
            if (changedProps.containsKey("editable")) {
                editBox.setEditable(parseBool("editable", true));
            }
            if (changedProps.containsKey("focused")) {
                editBox.setFocused(parseBool("focused", false));
            }
            // A hidden field must not keep the keyboard.
            if (!visible && editBox.isFocused()) {
                editBox.setFocused(false);
            }
        }
    }

    @Override
    protected void moved() {
        if (editBox != null) editBox.setPosition(x, y - drawnShift);
    }

    /**
     * The box is a widget on the screen too, so it stands where it is drawn, scroll and all, for
     * the focus and pointer that find it there; drawing it, inside a panel already shifted by the
     * same scroll, takes the shift back off.
     */
    public void drawnShift(int shift) {
        if (shift == drawnShift) return;
        drawnShift = shift;
        moved();
    }

    /** The box itself, for the screen to focus and narrate as it would any. */
    public EditBox box() {
        return editBox;
    }

    @Override
    public void render(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        if (editBox == null) return;
        if (drawnShift == 0) {
            editBox.extractRenderState(graphics);
            return;
        }
        var pose = graphics.pose();
        pose.pushMatrix();
        pose.translate(0, drawnShift);
        editBox.extractRenderState(graphics);
        pose.popMatrix();
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (editBox != null && isMouseOver(mouseX, mouseY)) {
            editBox.setFocused(true);
            return true;
        }
        if (editBox != null) {
            editBox.setFocused(false);
        }
        return false;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        // Only while it is taking typing: a box the arrow keys landed on waits for Enter, as the
        // game's own boxes do, and Tab always moves on, so the keyboard is never shut in a field.
        if (keyCode == InputConstants.KEY_TAB) return false;
        if (editBox != null && editBox.capturesInput()) {
            String submits = parseString("submits", "");
            if ((keyCode == InputConstants.KEY_RETURN || keyCode == InputConstants.KEY_NUMPADENTER)
                    && !submits.isEmpty() && context.sendAction() != null) {
                context.sendAction().accept(submits, Map.of("button", "0"));
                return true;
            }
            boolean handled = editBox.keyPressed(new KeyEvent(keyCode, scanCode, modifiers, false));
            // A focused field takes every key but escape, or the inventory key closes the screen.
            return handled || keyCode != InputConstants.KEY_ESCAPE;
        }
        return false;
    }

    @Override
    public boolean charTyped(char chr, int modifiers) {
        if (editBox != null && editBox.capturesInput()) {
            return editBox.charTyped(new CharacterEvent(chr));
        }
        return false;
    }

    @Override
    public boolean isNavigable() {
        return editBox != null;
    }

    public String getValue() {
        return editBox != null ? editBox.getValue() : "";
    }

    @Override
    public void carryOverFrom(PandoricalComponent previous) {
        super.carryOverFrom(previous);
        TextInputComponent old = (TextInputComponent) previous;
        if (editBox == null || old.editBox == null) return;
        editBox.setValue(old.editBox.getValue());
        editBox.setFocused(old.editBox.isFocused());
    }
}
