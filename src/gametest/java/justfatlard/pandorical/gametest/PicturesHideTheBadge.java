package justfatlard.pandorical.gametest;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import javax.imageio.ImageIO;
import justfatlard.pandorical.api.NoticeApi;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.client.hud.HudManager;
import justfatlard.pandorical.notice.Notices;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;

/**
 * A staged picture has no notice badge in its corner, though a notice is waiting, and the badge
 * is back once the staged world is left.
 *
 * <p>With the HUD shown again after staging, as a picture of a mod's own HUD shows it: staging hid
 * the badge only along with the rest of the HUD.
 *
 * <p>Two frames of one still scene, looking straight down at the ground, are compared: one with the
 * badge's overlay held by the client and one with it taken away. Where the badge is drawn they
 * differ. The whole frame, not the corner the badge is anchored to: a picture is taken at a size
 * other than the window the HUD is laid out in, so the badge lands nearer the middle.
 */
public final class PicturesHideTheBadge implements FabricClientGameTest {
	private static final String KIND = "pandorical-gametest:picture";

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.waitFor(s -> PandoricalApi.isAvailable(connection.getServerPlayer()));
			context.waitTicks(20);

			Pictures.stage(context, server, Pictures.MORNING);
			// As a picture of a mod's own HUD does (baby golems' card, a ship's helm): the HUD back on
			// over a staged scene, which is where the badge came in with it.
			context.runOnClient(client -> {
				if (client.gui.hud.isHidden()) client.gui.hud.toggle();
			});
			server.runCommand("tp @a 0 -58 0 0 90");
			server.runOnServer(s -> PandoricalApi.notices().offer(connection.getServerPlayer(),
				new NoticeApi.Notice("picture-1", KIND, "minecraft:bell", "Waiting through a picture", List.of(), 0)));
			context.waitFor(client -> HudManager.getActiveOverlays().containsKey(Notices.BADGE));
			Pictures.settle(context, connection);
			context.runOnClient(client -> client.gui.hud.getChat().clearMessages(false));

			Path lit = shot(context, "badge-held");
			context.runOnClient(client -> HudManager.getActiveOverlays().remove(Notices.BADGE));
			context.waitTicks(5);
			Path gone = shot(context, "badge-gone");

			int changed = changed(lit, gone);
			if (changed > 64) {
				throw new AssertionError("the notice badge is drawn in a staged picture: " + changed
					+ " pixels change when it is taken away");
			}
			server.runOnServer(s -> PandoricalApi.notices().withdrawAll(connection.getServerPlayer(), KIND));
		}
		context.waitTicks(10);
		if (context.computeOnClient(client -> justfatlard.pandorical.client.hud.HudRenderer.withheld(Notices.BADGE))) {
			throw new AssertionError("the notice badge is still held back after the staged world was left");
		}
		System.out.println("[pandorical test] PASSED PicturesHideTheBadge");
	}

	private static Path shot(ClientGameTestContext context, String name) {
		return context.takeScreenshot(TestScreenshotOptions.of(name)
			.withSize(Pictures.WIDTH, Pictures.HEIGHT).disableCounterPrefix());
	}

	/** Pixels that differ between two frames by more than noise. */
	private static int changed(Path a, Path b) {
		try {
			BufferedImage one = ImageIO.read(a.toFile()), two = ImageIO.read(b.toFile());
			int changed = 0;
			for (int y = 0; y < one.getHeight(); y++) {
				for (int x = 0; x < one.getWidth(); x++) {
					int p = one.getRGB(x, y), q = two.getRGB(x, y);
					int d = Math.max(Math.abs((p >> 16 & 255) - (q >> 16 & 255)),
						Math.max(Math.abs((p >> 8 & 255) - (q >> 8 & 255)), Math.abs((p & 255) - (q & 255))));
					if (d > 24) changed++;
				}
			}
			return changed;
		} catch (IOException e) {
			throw new AssertionError("could not read the frames " + a + " and " + b, e);
		}
	}
}
