package justfatlard.pandorical.gametest;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import javax.imageio.ImageIO;
import java.util.UUID;
import justfatlard.pandorical.client.skin.SkinOverrides;
import justfatlard.pandorical.protocol.SkinOverrideS2C;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.world.entity.player.PlayerSkin;

/**
 * A skin a server dresses a player in shows wherever their face does: on them in the world, and in the player list
 * the tab list, the Other Players and friends screens and the spectator menu draw from. Asked again, it is the same
 * skin, not one rebuilt every frame.
 */
public final class ListedFacesWearSkins implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, "pandorical", session -> {
			try {
				context.runOnClient(ListedFacesWearSkins::dress);
				session.waitTicks(5);
				check(context.computeOnClient(ListedFacesWearSkins::worn));
			} finally {
				context.runOnClient(client -> SkinOverrides.handle(new SkinOverrideS2C(client.player.getUUID(), new byte[0], false)));
			}
			System.out.println("[pandorical-test] listed faces wear skins passed");
		});
	}

	private static void dress(Minecraft client) {
		BufferedImage image = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
		for (int x = 0; x < 64; x++) for (int y = 0; y < 64; y++) image.setRGB(x, y, 0xFF3366CC);
		try (ByteArrayOutputStream png = new ByteArrayOutputStream()) {
			ImageIO.write(image, "png", png);
			SkinOverrides.handle(new SkinOverrideS2C(client.player.getUUID(), png.toByteArray(), false));
		} catch (Exception e) {
			throw new AssertionError("could not make a skin to wear", e);
		}
	}

	private static String worn(Minecraft client) {
		UUID me = client.player.getUUID();
		PlayerInfo listed = client.getConnection().getPlayerInfo(me);
		if (listed == null) return "the local player has no player list entry";

		String texture = "pandorical:skin/" + me.toString().replace("-", "");
		PlayerSkin face = listed.getSkin();
		if (!face.body().id().toString().equals(texture)) return "the player list shows " + face.body().id() + ", not the skin worn";
		if (listed.getSkin() != face) return "the player list rebuilds the worn skin each time it is asked";

		PlayerSkin body = client.player.getSkin();
		if (!body.body().id().toString().equals(texture)) return "the player wears " + body.body().id() + ", not the skin worn";
		if (client.player.getSkin() != body || listed.getSkin() != face) return "the player and the list rebuild each other's skin each time";

		return null;
	}

	private static void check(String verdict) {
		if (verdict != null) throw new AssertionError(verdict);
	}
}
