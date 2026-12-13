package justfatlard.pandorical.client.ambience;

import justfatlard.pandorical.client.screen.PandoricalContainerScreen;
import justfatlard.pandorical.client.screen.PandoricalScreen;
import justfatlard.pandorical.protocol.HushScreenS2C;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import org.jspecify.annotations.Nullable;

/**
 * A screen the server asked to hush everything else: while it is the screen open, every sound is
 * silent but the ones played to this player alone (a shaped sound sent with {@code playShapedTo})
 * and the interface's own clicks. Nothing is stopped or skipped: hushed sounds play on at no
 * volume, and are heard again, at the volume they would have had, the moment that screen is not
 * the one open any more, by its close button, Escape, the server, another screen or leaving.
 *
 * <p>The hush is worked out from the screen actually open, not kept as a flag something has to
 * remember to clear: a screen gone by any road unhushes alike.
 */
public final class ScreenHush {
    private ScreenHush() {}

    /** The screen the server asked to hush for; it may not be open yet, a container screen waiting on its menu. */
    private static @Nullable String asked;
    /** Whether that screen has been open, so its going ends the hush. */
    private static boolean seen;
    private static boolean hushing;

    public static void register() {
        ClientPlayNetworking.registerGlobalReceiver(HushScreenS2C.TYPE,
            (payload, context) -> context.client().execute(() -> asked(payload.screenId())));
        ClientTickEvents.END_CLIENT_TICK.register(ScreenHush::settle);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(ScreenHush::forget));
    }

    /** A screen definition arrived: whatever was hushing, the hush for this one comes after it, if at all. */
    public static void opening() {
        asked = null;
        seen = false;
    }

    private static void asked(String screenId) {
        asked = screenId;
        seen = false;
        settle(Minecraft.getInstance());
    }

    private static void forget() {
        asked = null;
        seen = false;
        settle(Minecraft.getInstance());
    }

    private static void settle(Minecraft client) {
        String open = openScreenId(client.gui.screen());
        if (asked != null) {
            if (asked.equals(open)) seen = true;
            else if (seen) {
                asked = null;
                seen = false;
            }
        }
        boolean now = asked != null && asked.equals(open);
        if (now == hushing) return;
        hushing = now;
        // Sounds already playing take their volume again; ticking ones would at their next tick anyway
        client.getSoundManager().refreshCategoryVolume(SoundSource.MASTER);
    }

    private static @Nullable String openScreenId(@Nullable Screen screen) {
        if (screen instanceof PandoricalScreen ps) return ps.getScreenId();
        if (screen instanceof PandoricalContainerScreen pcs) return pcs.getScreenId();
        return null;
    }

    /** Whether a hushing screen is open. */
    public static boolean hushing() {
        return hushing;
    }

    /** The share of its volume a sound keeps: all of it, or none while a screen hushes it. */
    public static float share(SoundInstance instance) {
        return hushes(instance) ? 0.0F : 1.0F;
    }

    /** Whether the open screen is what keeps this sound silent. */
    public static boolean hushes(SoundInstance instance) {
        if (!hushing) return false;
        if (instance.getSource() == SoundSource.UI) return false;
        return !(instance instanceof AmbienceSound.Voice voice && voice.addressed());
    }
}
