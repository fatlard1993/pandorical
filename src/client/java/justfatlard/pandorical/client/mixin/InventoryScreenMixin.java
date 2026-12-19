package justfatlard.pandorical.client.mixin;

import justfatlard.pandorical.client.inventory.ClientInventoryButtons;
import justfatlard.pandorical.client.inventory.ClientInventorySlotRegistry;
import justfatlard.pandorical.protocol.PlayerInventoryRegistrationsS2C;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.InventoryMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.gui.GuiPipeline;
/**
 * Draws backgrounds for the slots in {@link ClientInventorySlotRegistry}, which vanilla's
 * background texture does not have.
 *
 * <p>Extends {@link AbstractContainerScreen} only to reach {@code leftPos}/{@code topPos}. Vanilla
 * draws and hit-tests slots against that live origin, which the recipe book pane shifts, so
 * anything positioned from screen centre drifts off its slot when the book opens.
 */
@Environment(EnvType.CLIENT)
@Mixin(InventoryScreen.class)
public abstract class InventoryScreenMixin extends AbstractContainerScreen<InventoryMenu> {

    private InventoryScreenMixin() {
        super(null, null, null);
    }

    private static final int BUTTON_FACE  = 0xFF8B8B8B;
    private static final int BUTTON_HOVER = 0xFFA8A8A8;
    private static final int BUTTON_TEXT  = 0xFF373737;

    // Colors matching ItemSlotComponent.render()
    private static final int SLOT_BORDER_DARK  = 0xFF373737;
    private static final int SLOT_BORDER_LIGHT = 0xFFFFFFFF;
    private static final int SLOT_INNER        = 0xFF8B8B8B;

    /**
     * A texture id from the server, or null if it is not one. Drawing happens every frame and
     * {@code Identifier.parse} throws on a bad id, which would take the client down over a typo.
     */
    @Unique
    private static Identifier pandorical$id(String value) {
        return value == null || value.isEmpty() ? null : Identifier.tryParse(value);
    }

    /** The keyboard's stand-ins for the declared buttons, for the list they were made from. */
    @Unique
    private final java.util.List<justfatlard.pandorical.client.inventory.InventoryButtonWidget> pandorical$standIns = new java.util.ArrayList<>();
    @Unique
    private java.util.List<?> pandorical$standInsFor;

    /**
     * Kept in step every frame: the server can change the buttons while the screen is open, a
     * resize clears every widget, and the recipe book moves the panel.
     */
    @Unique
    private void pandorical$syncStandIns() {
        var buttons = ClientInventoryButtons.all();
        boolean cleared = !pandorical$standIns.isEmpty() && !this.children().contains(pandorical$standIns.get(0));
        if (buttons != pandorical$standInsFor || cleared) {
            for (var old : pandorical$standIns) this.removeWidget(old);
            pandorical$standIns.clear();
            for (var button : buttons) {
                var standIn = new justfatlard.pandorical.client.inventory.InventoryButtonWidget(button);
                pandorical$standIns.add(standIn);
                this.addWidget(standIn);
            }
            pandorical$standInsFor = buttons;
        }
        for (var standIn : pandorical$standIns) standIn.follow(this.leftPos, this.topPos);
    }

    /** HEAD, so vanilla draws the slot items on top of these backgrounds. */
    @Inject(method = "extractRenderState", at = @At("HEAD"))
    private void pandorical$drawExtraSlotBackgrounds(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        pandorical$syncStandIns();
        for (PlayerInventoryRegistrationsS2C.SlotGroup group : ClientInventorySlotRegistry.getGroups()) {
            for (PlayerInventoryRegistrationsS2C.SlotPosition pos : group.slots()) {
                int ax = this.leftPos + pos.screenX() - 1;
                int ay = this.topPos + pos.screenY() - 1;

                int bx = ax + 18;
                int by = ay + 18;
                graphics.fill(ax,      ay,      bx,      ay + 1,  SLOT_BORDER_DARK);
                graphics.fill(ax,      ay,      ax + 1,  by,      SLOT_BORDER_DARK);
                graphics.fill(ax,      by - 1,  bx,      by,      SLOT_BORDER_LIGHT);
                graphics.fill(bx - 1,  ay,      bx,      by,      SLOT_BORDER_LIGHT);
                graphics.fill(ax + 1,  ay + 1,  bx - 1,  by - 1,  SLOT_INNER);

                Identifier sprite = pandorical$id(pos.backgroundSprite());
                if (sprite != null) {
                    graphics.blitSprite(GuiPipeline.TEXTURED, sprite, ax, ay, 18, 18);
                }
            }
        }
    }

    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void pandorical$drawInventoryButtons(GuiGraphicsExtractor graphics, CallbackInfo ci) {
    	int mouseX = graphics.mouseX();
    	int mouseY = graphics.mouseY();
        var buttons = ClientInventoryButtons.all();
        if (buttons.isEmpty()) return;

        var font = Minecraft.getInstance().font;
        for (var button : buttons) {
            int bx = this.leftPos + button.screenX();
            int by = this.topPos + button.screenY();
            int size = button.size();
            boolean over = mouseX >= bx && mouseX < bx + size && mouseY >= by && mouseY < by + size;

            boolean focused = this.getFocused() instanceof justfatlard.pandorical.client.inventory.InventoryButtonWidget standIn
                && standIn.button() == button && Minecraft.getInstance().getLastInputType().isKeyboard();
            graphics.fill(bx, by, bx + size, by + size, focused ? 0xFFFFFFFF : SLOT_BORDER_DARK);
            graphics.fill(bx + 1, by + 1, bx + size - 1, by + size - 1,
                over || focused ? BUTTON_HOVER : BUTTON_FACE);
            String name = ClientInventoryButtons.nameOf(button);
            if (name != null && !name.isEmpty() && (over || focused)) {
                justfatlard.pandorical.client.screen.WidgetTooltip.show(graphics, net.minecraft.network.chat.Component.literal(name),
                    bx, by, size, size, mouseX, mouseY, !over);
            }

            // A face is a sprite id or a character to draw; only a sprite id contains a colon.
            String face = button.glyph();
            if (face.indexOf(':') >= 0) {
                Identifier id = pandorical$id(face);
                // A glyph like "12:30" has a colon and is not an id; drawing must not throw.
                if (id != null) {
                    graphics.blitSprite(GuiPipeline.TEXTURED, id, bx + 1, by + 1, size - 2, size - 2);
                    continue;
                }
            }
            int gx = bx + (size - font.width(face)) / 2;
            int gy = by + (size - font.lineHeight) / 2 + 1;
            graphics.text(font, face, gx, gy, BUTTON_TEXT, false);
        }
    }
}
