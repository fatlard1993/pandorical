package justfatlard.pandorical.client.inventory;

import justfatlard.pandorical.client.mixin.ContainerPanelAccessor;
import justfatlard.pandorical.protocol.MenuButtonC2S;
import justfatlard.pandorical.protocol.MenuButtonsS2C;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** The buttons mods put on the open container screen: the game's own widgets, so keys and the narrator work them. */
@Environment(EnvType.CLIENT)
public final class ClientMenuButtons {
    private ClientMenuButtons() {}

    /** For the menu last given any; one with another container id is not theirs. */
    private static MenuButtonsS2C current;

    public static void register() {
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> addTo(screen));
    }

    public static void handle(MenuButtonsS2C payload) {
        current = payload;
        addTo(Minecraft.getInstance().gui.screen());
    }

    public static void clear() {
        current = null;
    }

    private static void addTo(Screen screen) {
        if (current == null || !(screen instanceof AbstractContainerScreen<?> container)
            || container.getMenu().containerId != current.containerId()) return;
        var widgets = Screens.getWidgets(screen);
        widgets.removeIf(widget -> widget instanceof MenuButtonWidget);
        for (MenuButtonsS2C.Button button : current.buttons()) widgets.add(new MenuButtonWidget(container, current.containerId(), button));
    }

    public static final class MenuButtonWidget extends AbstractButton {
        private final AbstractContainerScreen<?> screen;
        private final int containerId;
        private final MenuButtonsS2C.Button button;
        private final ItemStack icon;

        private MenuButtonWidget(AbstractContainerScreen<?> screen, int containerId, MenuButtonsS2C.Button button) {
            super(0, 0, justfatlard.pandorical.api.MenuButtonApi.WIDTH, justfatlard.pandorical.api.MenuButtonApi.HEIGHT, Component.literal(button.name()));
            this.screen = screen;
            this.containerId = containerId;
            this.button = button;
            Identifier item = Identifier.tryParse(button.item());
            this.icon = new ItemStack(item == null ? Items.AIR : BuiltInRegistries.ITEM.getOptional(item).orElse(Items.AIR));
            setTooltip(Tooltip.create(Component.literal(button.name())));
            follow();
        }

        private void follow() {
            ContainerPanelAccessor panel = (ContainerPanelAccessor) screen;
            setPosition(panel.pandorical$leftPos() + button.x(), panel.pandorical$topPos() + button.y());
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor graphics) {
            follow();
            extractDefaultSprite(graphics);
            graphics.fakeItem(icon, getX() + (getWidth() - 16) / 2, getY() + (getHeight() - 16) / 2);
        }

        @Override
        public void onPress(InputWithModifiers input) {
            ClientPlayNetworking.send(new MenuButtonC2S(containerId, button.id()));
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }
}
