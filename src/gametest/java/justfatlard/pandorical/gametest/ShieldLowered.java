package justfatlard.pandorical.gametest;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;

import javax.imageio.ImageIO;

import justfatlard.pandorical.client.animation.ShieldHeight;
import justfatlard.pandorical.client.settings.ClientSettings;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * A shield in the off hand, looking up at an empty sky: lowered all the way by the off hand's
 * setting, the corner of the screen it was held in changes; lowered by the main hand's instead, it
 * stays where the game draws it.
 */
public final class ShieldLowered implements FabricClientGameTest {

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = Pictures.world(context, 1L)) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			Pictures.stage(context, server, Pictures.MORNING);
			// Staged as a spectator with the HUD hidden, which hides the hand too.
			server.runCommand("gamemode creative @a");
			context.runOnClient(client -> {
				if (client.gui.hud.isHidden()) client.gui.hud.toggle();
			});
			server.runOnServer(s -> connection.getServerPlayer().setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD)));
			Vec3 eye = server.computeOnServer(s -> connection.getServerPlayer().position());
			Pictures.look(server, eye, eye.add(0.01, 50, 0));
			context.waitFor(client -> client.player.getOffhandItem().is(Items.SHIELD));

			ClientSettings.SettingImpl offHand = setting(context, "shield_lowered_off_hand");
			ClientSettings.SettingImpl mainHand = setting(context, "shield_lowered_main_hand");
			check(offHand.enabled() && mainHand.enabled(), "the shield settings are switched off with no shield mod installed");

			offer(context, offHand, "0");
			offer(context, mainHand, "0");
			Path vanilla = take(context, connection, "shield-vanilla");
			offer(context, offHand, "100");
			check(context.computeOnClient(client -> ShieldHeight.drop(client.player.getOffhandItem(), InteractionHand.OFF_HAND)) > 0F,
				"a shield lowered all the way is not drawn lower");
			Path lowered = take(context, connection, "shield-lowered");
			offer(context, offHand, "0");
			offer(context, mainHand, "100");
			Path otherHand = take(context, connection, "shield-other-hand-lowered");

			double moved = difference(vanilla, lowered), stayed = difference(vanilla, otherHand);
			check(moved > 4 * Math.max(stayed, 1.0),
				"lowering the off hand's shield changed its corner by " + moved + " on average, and lowering the main hand's changed it by " + stayed);
		} finally {
			for (String key : new String[] {"shield_lowered_off_hand", "shield_lowered_main_hand"}) {
				context.runOnClient(client -> ClientSettings.INSTANCE.groupOf("pandorical").items().stream()
					.filter(item -> item.key.equals(key)).findFirst().ifPresent(item -> item.offer("0")));
			}
		}
		System.out.println("[pandorical test] PASSED ShieldLowered");
	}

	/** Settled and taken, left in the run folder: this test reads it, and the readme does not show it. */
	private static Path take(ClientGameTestContext context, TestServerConnection connection, String name) {
		Pictures.settle(context, connection);
		context.runOnClient(client -> client.gui.hud.getChat().clearMessages(false));
		context.waitTick();
		return context.takeScreenshot(TestScreenshotOptions.of(name).withSize(Pictures.WIDTH, Pictures.HEIGHT).disableCounterPrefix());
	}

	private static ClientSettings.SettingImpl setting(ClientGameTestContext context, String key) {
		return context.computeOnClient(client -> ClientSettings.INSTANCE.groupOf("pandorical")
			.items().stream().filter(item -> item.key.equals(key)).findFirst().orElseThrow());
	}

	private static void offer(ClientGameTestContext context, ClientSettings.SettingImpl setting, String value) {
		String why = context.computeOnClient(client -> setting.offer(value));
		check(why == null, "the shield setting refused " + value + ": " + why);
		context.waitTick();
	}

	/** Mean channel difference over the lower left quarter of the frame, where the off hand is drawn. */
	private static double difference(Path a, Path b) {
		try {
			BufferedImage one = ImageIO.read(a.toFile()), two = ImageIO.read(b.toFile());
			int width = one.getWidth(), height = one.getHeight();
			long total = 0;
			int count = 0;
			for (int x = 0; x < width / 2; x += 4) {
				for (int y = height / 2; y < height; y += 4) {
					int p = one.getRGB(x, y), q = two.getRGB(x, y);
					for (int shift = 0; shift <= 16; shift += 8) total += Math.abs(((p >> shift) & 0xFF) - ((q >> shift) & 0xFF));
					count += 3;
				}
			}
			return (double) total / count;
		} catch (IOException e) {
			throw new AssertionError("could not read the shots", e);
		}
	}

	private static void check(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}
}
