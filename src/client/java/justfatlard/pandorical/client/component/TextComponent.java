package justfatlard.pandorical.client.component;

import justfatlard.pandorical.protocol.ComponentDef;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import justfatlard.pandorical.client.hint.InputHints;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class TextComponent extends AbstractComponent {
    private String displayText;
    private int color;
    private boolean shadow;
    private int wrapWidth;
    private int maxLines;
    private String align;
    private List<String> cachedLines;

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
        // Plain text wins - only the server knows this player's binding - except on a pad, where
        // the .controller line is the true one. A component with only a key is unchanged.
        String textKey = props.get("text_key");
        String plain = parseString("text", "");
        boolean padSaysBetter = textKey != null && InputHints.controller()
            && Language.getInstance().has(textKey + InputHints.SUFFIX);
        if (textKey != null && (plain.isEmpty() || padSaysBetter)) {
            displayText = Component.translatable(textKey).getString();
        } else {
            displayText = plain;
        }
        color = parseColor("color", 0xFFFFFFFF);
        trackColor("color", color);
        shadow = parseBool("shadow", false);
        wrapWidth = parseInt("wrap_width", 0);
        maxLines = parseInt("max_lines", 0);
        align = parseString("align", "left");
        cachedLines = null;
    }

    @Override
    public void render(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        if (displayText.isEmpty()) return;

        int renderColor = interpolatedColor("color", 0xFFFFFFFF, delta);
        if (wrapWidth > 0) {
            renderWrapped(graphics, renderColor);
        } else {
            graphics.text(context.font(), displayText, alignedX(displayText), y, renderColor, shadow);
        }
    }

    private int alignedX(String line) {
        return switch (align) {
            case "center" -> x + (width - context.font().width(line)) / 2;
            case "right" -> x + width - context.font().width(line);
            default -> x;
        };
    }

    private static final int LINE_HEIGHT = 11;

    private void renderWrapped(GuiGraphicsExtractor graphics, int renderColor) {
        if (cachedLines == null) {
            cachedLines = wrapText(context.font(), displayText, wrapWidth);
            if (maxLines > 0 && cachedLines.size() > maxLines) {
                cachedLines = new ArrayList<>(cachedLines.subList(0, maxLines));
                cachedLines.set(maxLines - 1, ellipsise(cachedLines.get(maxLines - 1)));
            }
        }

        int lineY = y;
        for (String line : cachedLines) {
            graphics.text(context.font(), line, alignedX(line), lineY, renderColor, shadow);
            lineY += LINE_HEIGHT;
        }
    }

    private static final String ELLIPSIS = "...";

    private String ellipsise(String line) {
        String trimmed = line;
        while (!trimmed.isEmpty() && context.font().width(trimmed + ELLIPSIS) > wrapWidth) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed + ELLIPSIS;
    }

    /** Broken where the text breaks its own lines, and at spaces where a line is too wide. The font draws a line break as a glyph. */
    public static List<String> wrapText(Font font, String text, int maxWidth) {
        List<String> lines = new ArrayList<>();
        for (String written : text.stripTrailing().split("\\R", -1)) {
            StringBuilder line = new StringBuilder();
            for (String word : written.split(" ")) {
                String longer = line.isEmpty() ? word : line + " " + word;
                if (!line.isEmpty() && font.width(longer) > maxWidth) {
                    lines.add(line.toString());
                    line = new StringBuilder(word);
                } else {
                    line = new StringBuilder(longer);
                }
            }
            lines.add(line.toString());
        }
        return lines;
    }
}
