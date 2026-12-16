package justfatlard.pandorical.client.component;

import justfatlard.pandorical.client.screen.HeldInput;
import com.mojang.blaze3d.platform.InputConstants;
import justfatlard.pandorical.api.ComponentType;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.Map;
import java.util.StringJoiner;

/** See {@link ComponentType#KEYS}. Polled each tick, so a key let go while the window was elsewhere still lets go. */
public class KeysComponent extends AbstractComponent {
    private record Watched(String name, HeldInput.Hold hold) {}

    /** In the order they are reported. */
    private static final Watched[] WATCHED = {
        new Watched("up", HeldInput.Hold.UP),
        new Watched("down", HeldInput.Hold.DOWN),
        new Watched("left", HeldInput.Hold.LEFT),
        new Watched("right", HeldInput.Hold.RIGHT),
        new Watched("use", HeldInput.Hold.USE),
    };

    private String reported = "";

    @Override
    public void render(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
    }

    @Override
    public void tick() {
        super.tick();
        HeldInput.reading(this, visible);
        report(visible ? held() : "");
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!visible || !HeldInput.counts(keyCode)) return false;
        report(held());
        return true;
    }

    @Override
    public void removed() {
        HeldInput.reading(this, false);
        report("");
    }

    private void report(String now) {
        if (now.equals(reported)) return;
        reported = now;
        context.sendAction().accept(id, Map.of(ComponentType.KEYS_HELD, now));
    }

    private static String held() {
        StringJoiner names = new StringJoiner(",");
        for (Watched watched : WATCHED) {
            if (HeldInput.isHeld(watched.hold())) names.add(watched.name());
        }
        return names.toString();
    }
}
