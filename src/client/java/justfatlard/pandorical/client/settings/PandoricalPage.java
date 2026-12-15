package justfatlard.pandorical.client.settings;

import justfatlard.pandorical.client.actions.ActionMenus;
import justfatlard.pandorical.client.ambience.Ambience;
import justfatlard.pandorical.client.ambience.InventorySounds;
import justfatlard.pandorical.client.animation.ClientOrientations;
import justfatlard.pandorical.client.animation.RiderView;
import justfatlard.pandorical.client.animation.ShieldHeight;
import justfatlard.pandorical.client.api.ClientSettingsApi;
import justfatlard.pandorical.client.chat.ChatFaces;
import justfatlard.pandorical.Diagnostics;
import justfatlard.pandorical.client.portal.Crossing;
import justfatlard.pandorical.client.render.DarkLoading;
import justfatlard.pandorical.client.render.DynamicLights;
import justfatlard.pandorical.client.render.EffectTimers;
import justfatlard.pandorical.client.render.ScreenOverlays;

/**
 * Pandorical's own client settings, declared in one place in the order the page shows them: a
 * section for each feature or theme, folded, with the feature's on/off switch at the top of its
 * section rather than in a list of switches above every heading.
 *
 * <p>In one place because a section is a page position, and the features register at different
 * points of start-up: each declaring its own would put the sections in start-up order, and a
 * setting declared outside a section is lifted above the page's first heading.
 */
public final class PandoricalPage {
    private PandoricalPage() {}

    public static void declare() {
        ClientSettingsApi.Group group = ClientSettings.INSTANCE.group("pandorical", "Pandorical");

        group.section("General", "Moving items about, and the menus you open with a key", true);
        if (Diagnostics.windowsClient()) {
            group.toggle("loadGuard", "Load guard",
                "Loads a little slower on Windows, to dodge a crash some Windows players get while loading",
                Diagnostics::guarding, Diagnostics::setGuarding);
        }
        ContainerHabits.settings(group);
        ActionMenus.settings(group);

        group.section("Riding and portals", "Where the view goes riding something, and portals you can see through", true);
        ClientOrientations.settings(group);
        RiderView.settings(group);
        Crossing.settings(group);

        ShieldHeight.settings(group);
        ScreenOverlays.settings(group);
        DynamicLights.settings(group);
        EffectTimers.settings(group);
        DarkLoading.settings(group);
        justfatlard.pandorical.client.render.Culling.settings(group);

        group.section("Sounds", "Sounds for what you do in your inventory, and the world's ambience layered by where you are", true);
        InventorySounds.settings(group);
        Ambience.settings(group);

        ChatFaces.settings(group);
    }
}
