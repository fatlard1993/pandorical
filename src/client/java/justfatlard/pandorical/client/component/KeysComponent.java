package justfatlard.pandorical.client.component;

import com.mojang.blaze3d.platform.InputConstants;
import justfatlard.pandorical.api.ComponentType;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.Map;
import java.util.StringJoiner;

/** See {@link ComponentType#KEYS}. Polled each tick, so a key let go while the window was elsewhere still lets go. */
public class KeysComponent extends AbstractComponent {
    private record Held(String name, int[] keys) {}

    private static final Held[] WATCHED = {
        new Held("up", new int[] {InputConstants.KEY_W, InputConstants.KEY_UP}),
        new Held("down", new int[] {InputConstants.KEY_S, InputConstants.KEY_DOWN}),
        new Held("left", new int[] {InputConstants.KEY_A, InputConstants.KEY_LEFT}),
        new Held("right", new int[] {InputConstants.KEY_D, InputConstants.KEY_RIGHT}),
        new Held("use", new int[] {InputConstants.KEY_SPACE, InputConstants.KEY_E, InputConstants.KEY_RETURN}),
    };

    private String reported = "";

    @Override
    public void render(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
    }

    @Override
    public void tick() {
        super.tick();
        report(visible ? held() : "");
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!visible || !watched(keyCode)) return false;
        report(held());
        return true;
    }

    @Override
    public void removed() {
        report("");
    }

    private void report(String now) {
        if (now.equals(reported)) return;
        reported = now;
        context.sendAction().accept(id, Map.of(ComponentType.KEYS_HELD, now));
    }

    private static String held() {
        StringJoiner names = new StringJoiner(",");
        for (Held held : WATCHED) {
            for (int key : held.keys()) {
                if (InputConstants.isKeyDown(key)) {
                    names.add(held.name());
                    break;
                }
            }
        }
        return names.toString();
    }

    private static boolean watched(int keyCode) {
        for (Held held : WATCHED) {
            for (int key : held.keys()) {
                if (key == keyCode) return true;
            }
        }
        return false;
    }
}
