package justfatlard.pandorical.client.screen;

import justfatlard.pandorical.api.NavigableScreen;
import justfatlard.pandorical.client.component.*;
import justfatlard.pandorical.protocol.ComponentUpdate;
import justfatlard.pandorical.protocol.OpenScreenS2C;
import justfatlard.pandorical.screen.PandoricalMenu;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.components.inventory.SlotGroup;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

import java.util.List;
import java.util.Map;
import java.util.Optional;

public class PandoricalContainerScreen extends AbstractContainerScreen<PandoricalMenu> implements NavigableScreen {
    private final OpenScreenS2C screenDef;
    private final ScreenComponents components = new ScreenComponents();

    public PandoricalContainerScreen(PandoricalMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title,
              menu.getScreenDef() != null ? menu.getScreenDef().width() : 176,
              menu.getScreenDef() != null ? menu.getScreenDef().height() : 166);
        this.screenDef = menu.getScreenDef();
        this.inventoryLabelY = 1000;
        this.titleLabelX = 1000;
    }

    @Override
    protected void init() {
        super.init();

        if (screenDef == null) {
            components.clear();
            return;
        }

        ComponentContext context = new ComponentContext(
            screenDef.screenId(),
            screenDef.screenType(),
            this.leftPos, this.topPos,
            this.font,
            this::sendAction,
            this.menu
        );

        components.rebuild(screenDef.components(), context, this.leftPos, this.topPos);
        syncSlotWidgets();
        components.syncWidgets(this, this::addWidget);
    }

    /**
     * Each slot is drawn, clicked and focused through a widget built from the slot's position at the time, and the
     * components place the slots only after super.init has built them, so a move means building them again.
     */
    private void syncSlotWidgets() {
        if (menu.takeSlotsMoved()) updateSlotWidgets();
    }

    @Override
    public void containerTick() {
        super.containerTick();
        components.tick();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context) {
        int mouseX = context.mouseX();
        int mouseY = context.mouseY();
        float delta = context.partialTicks();
        super.extractRenderState(context);

        // Over the slot items, under the tooltip.
        components.renderOverlays(context, mouseX, mouseY, delta);
        components.renderFocus(this, context);
        components.renderChat(this, context, mouseX, mouseY, delta);
    }

    /**
     * Components draw before super so they sit under both other mods' widgets and the slot items;
     * {@code extractContents} draws widgets first, then slots.
     */
    @Override
    public void extractContents(GuiGraphicsExtractor context) {
        int mouseX = context.mouseX();
        int mouseY = context.mouseY();
        float delta = context.partialTicks();
        components.syncWidgets(this, this::addWidget);
        components.render(context, mouseX, mouseY, delta);
        super.extractContents(context);
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor context) {
    }

    /**
     * The game takes a kind of slot for one box around all of them, and every slot a mod's screen has is one kind:
     * with some on either side of it, another mod's button was inside the box and never got its click.
     */
    @Override
    public Optional<GuiEventListener> getChildAt(double x, double y) {
        for (GuiEventListener child : children()) {
            if (!child.isMouseOver(x, y)) continue;
            if (child instanceof SlotGroup group && group.children().stream().noneMatch(slot -> slot.isMouseOver(x, y))) continue;
            return Optional.of(child);
        }
        return Optional.empty();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean doubleClick) {
        if (components.mouseClicked(click)) {
            return true;
        }
        return super.mouseClicked(click, doubleClick);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (components.keyPressed(event)) {
            return true;
        }
        if (components.navigate(this, event, this::addWidget, this::changeFocus)) {
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (components.charTyped(event)) {
            return true;
        }
        return super.charTyped(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (components.mouseScrolled(mouseX, mouseY, verticalAmount)) {
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (components.mouseReleased(event)) {
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public List<NavRegion> navRegions() {
        return components.navRegions();
    }

    public void applyUpdates(List<ComponentUpdate> updates) {
        components.applyUpdates(updates);
        syncSlotWidgets();
    }

    /** The recipe book category this screen crafts from, for a recipe-book mod to read. */
    public Optional<String> getRecipeStation() {
        return screenDef == null ? Optional.empty() : screenDef.recipeStation();
    }

    /** The panel's top-left on screen; it moves with the recipe book pane. */
    public int getPanelX() {
        return this.leftPos;
    }

    public int getPanelY() {
        return this.topPos;
    }

    public String getScreenId() {
        return screenDef != null ? screenDef.screenId() : null;
    }

    /** Whether the components have already been told the screen is going. */
    private boolean componentsRemoved;

    @Override
    public void onClose() {
        // Components first: what they report on the way out must reach the server before the
        // close does, which forgets the screen and drops anything after it.
        removeComponents();
        if (screenDef != null) {
            sendAction("_screen", Map.of());
        }
        super.onClose();
    }

    @Override
    public void removed() {
        super.removed();
        removeComponents();
    }

    private void removeComponents() {
        if (componentsRemoved) return;
        componentsRemoved = true;
        components.removed();
    }

    private void sendAction(String componentId, Map<String, String> data) {
        if (screenDef != null) {
            ScreenHelper.sendAction(screenDef.screenId(), componentId, data);
        }
    }
}
