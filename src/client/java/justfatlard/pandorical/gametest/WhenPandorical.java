package justfatlard.pandorical.gametest;

import justfatlard.pandorical.client.hud.HudRenderer;
import justfatlard.pandorical.client.screen.PandoricalScreen;
import justfatlard.pandorical.notice.Notices;
import justfatlard.pandorical.protocol.OpenScreenS2C;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screens.Screen;

/**
 * What Pictures does only when Pandorical runs. Its own class, so that Pictures loads in a mod that
 * only compiles against Pandorical and does not run with it: there Pandorical's classes are not on
 * the classpath, and this class is never touched.
 */
final class WhenPandorical {
	private WhenPandorical() {}

	static boolean loaded() {
		return FabricLoader.getInstance().isModLoaded("pandorical");
	}

	/** Hold the notice badge back from the frame, or let it show again. */
	static void holdBadge(boolean held) {
		HudRenderer.withhold(Notices.BADGE, held);
	}

	/** The width and height of the panel a Pandorical screen centres, or null for any other screen. */
	static int[] panelSize(Screen screen) throws ReflectiveOperationException {
		if (!(screen instanceof PandoricalScreen pandorical)) return null;
		var definition = PandoricalScreen.class.getDeclaredField("screenDef");
		definition.setAccessible(true);
		var def = (OpenScreenS2C) definition.get(pandorical);
		return new int[] {def.width(), def.height()};
	}
}
