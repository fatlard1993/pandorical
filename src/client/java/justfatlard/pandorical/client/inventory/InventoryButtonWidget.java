package justfatlard.pandorical.client.inventory;

import justfatlard.pandorical.protocol.InventoryButtonsS2C;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;

/**
 * Stands in for one server-declared inventory button, so Tab reaches it, Enter or Space presses it
 * and the narrator reads its name. The button is drawn and clicked by {@code InventoryScreenMixin};
 * this one draws nothing and is never under the mouse.
 */
@Environment(EnvType.CLIENT)
public final class InventoryButtonWidget extends AbstractButton {
    private final InventoryButtonsS2C.Button button;

    public InventoryButtonWidget(InventoryButtonsS2C.Button button) {
        super(0, 0, button.size(), button.size(), Component.empty());
        this.button = button;
    }

    public InventoryButtonsS2C.Button button() {
        return button;
    }

    /** Where the panel is now, and what the server calls the button now. */
    public void follow(int panelX, int panelY) {
        setPosition(panelX + button.screenX(), panelY + button.screenY());
        setMessage(spokenName(button));
    }

    /** The server's name for it, or its face when that is a character, or its id. */
    public static Component spokenName(InventoryButtonsS2C.Button button) {
        String name = ClientInventoryButtons.nameOf(button);
        if (name != null && !name.isEmpty()) return Component.literal(name);
        if (button.glyph().indexOf(':') < 0 && !button.glyph().isBlank()) return Component.literal(button.glyph());
        return Component.literal(button.id().replace('_', ' '));
    }

    @Override
    public void onPress(InputWithModifiers input) {
        ClientInventoryButtons.press(button);
    }

    /** Pressing sounds through ClientInventoryButtons.press, as a click on the button does. */
    @Override
    public void playDownSound(SoundManager sounds) {}

    @Override
    protected void extractContents(GuiGraphicsExtractor graphics) {}

    @Override
    public boolean isMouseOver(double mouseX, double mouseY) {
        return false;
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        defaultButtonNarrationText(output);
    }
}
