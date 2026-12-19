package justfatlard.pandorical.client.component;

import justfatlard.pandorical.api.ComponentType;
import justfatlard.pandorical.protocol.ComponentDef;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.scores.TeamColor;

import java.util.Map;

import net.minecraft.client.gui.GuiPipeline;
/** Clickable button that sends a ScreenActionC2S on click. */
public class ButtonComponent extends AbstractComponent {
    private String label;
    private Identifier icon;
    private Component tooltip;
    private boolean enabled;
    private String style;
    private boolean hovered;

    private static final int ICON_INSET = 1;

    private static final int ACCENT_WIDTH = 3;

    private int accent;

    private static final Identifier SPRITE_NORMAL = Identifier.parse("minecraft:widget/button");
    private static final Identifier SPRITE_HOVER = Identifier.parse("minecraft:widget/button_highlighted");
    private static final Identifier SPRITE_DISABLED = Identifier.parse("minecraft:widget/button_disabled");
    private static final int TEXT_NORMAL = 0xFFFFFFFF;
    private static final int TEXT_DISABLED = 0xFFA0A0A0;

    @Override
    public void init(ComponentDef def, ComponentContext context) {
        super.init(def, context);
        parseStyle();
    }

    @Override
    public void updateProps(Map<String, String> changedProps) {
        super.updateProps(changedProps);
        parseStyle();
    }

    private void parseStyle() {
        String labelKey = props.get("label_key");
        if (labelKey != null) {
            label = Component.translatable(labelKey).getString();
        } else {
            label = parseString("label", "");
        }
        String iconId = props.get(ComponentType.PROP_ICON);
        icon = (iconId == null || iconId.isEmpty()) ? null : Identifier.tryParse(iconId);
        String tooltipKey = props.get(ComponentType.PROP_TOOLTIP_KEY);
        String tooltipText = props.get(ComponentType.PROP_TOOLTIP);
        tooltip = tooltipKey != null && !tooltipKey.isEmpty() ? Component.translatable(tooltipKey)
            : tooltipText != null && !tooltipText.isEmpty() ? Component.literal(tooltipText) : null;
        enabled = parseBool("enabled", true);
        style = parseString("style", "default");
        accent = parseColor("accent", 0);
    }

    @Override
    public void render(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        hovered = isMouseOver(mouseX, mouseY) && enabled;
        if (tooltip != null && isMouseOver(mouseX, mouseY)) {
            justfatlard.pandorical.client.screen.WidgetTooltip.show(graphics, tooltip, x, y, width, height, mouseX, mouseY, false);
        }

        boolean pressed = enabled && "pressed".equals(style);
        Identifier face = !enabled || pressed ? SPRITE_DISABLED : hovered ? SPRITE_HOVER : SPRITE_NORMAL;
        graphics.blitSprite(GuiPipeline.TEXTURED, face, x, y, width, height);

        if (accent != 0 && enabled) {
            graphics.fill(x + 2, y + 2, x + 2 + ACCENT_WIDTH, y + height - 2, accent);
        }

        if (icon != null) {
            graphics.blitSprite(GuiPipeline.TEXTURED, icon,
                x + ICON_INSET, y + ICON_INSET,
                width - ICON_INSET * 2, height - ICON_INSET * 2);
            return;
        }

        int textColor;
        if (!enabled) {
            textColor = TEXT_DISABLED;
        } else if (pressed) {
            textColor = 0xFFFFFF80;
        } else if ("accepted".equals(style)) {
            textColor = 0xFF000000 | TeamColor.GREEN.rgb();
        } else {
            textColor = TEXT_NORMAL;
        }

        drawLabel(graphics, textColor);
    }

    private static final int LABEL_INSET = 4;

    private static final float MIN_LABEL_SCALE = 0.55F;

    private static final String ELLIPSIS = "...";

    /** Shrinks the label to fit, down to {@link #MIN_LABEL_SCALE}, then trims its tail. */
    private void drawLabel(GuiGraphicsExtractor graphics, int textColor) {
        var font = context.font();
        int room = Math.max(1, width - LABEL_INSET * 2);

        String shown = label;
        int textWidth = font.width(shown);
        float scale = 1.0F;

        if (textWidth > room) {
            scale = Math.max(MIN_LABEL_SCALE, room / (float) textWidth);
            while (shown.length() > ELLIPSIS.length() && font.width(shown + ELLIPSIS) * scale > room) {
                shown = shown.substring(0, shown.length() - 1);
            }
            if (!shown.equals(label)) shown = shown + ELLIPSIS;
            textWidth = font.width(shown);
        }

        float centerX = x + width / 2.0F;
        float centerY = y + height / 2.0F;

        var pose = graphics.pose();
        pose.pushMatrix();
        pose.translate(centerX, centerY);
        pose.scale(scale, scale);
        graphics.text(font, shown, -textWidth / 2, -4, textColor, true);
        pose.popMatrix();
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (enabled && isMouseOver(mouseX, mouseY)) {
            context.sendAction().accept(id, Map.of("button", String.valueOf(button)));
            return true;
        }
        return false;
    }

    @Override
    public boolean isNavigable() {
        return enabled;
    }

    public Component tooltip() {
        return tooltip;
    }

    /** What the narrator calls it: its label, or for a picture with no words, its tooltip. */
    public Component spokenName() {
        if (label != null && !label.isEmpty()) return Component.literal(label);
        return tooltip != null ? tooltip : Component.empty();
    }
}
