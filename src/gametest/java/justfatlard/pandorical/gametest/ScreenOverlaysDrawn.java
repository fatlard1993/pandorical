package justfatlard.pandorical.gametest;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import javax.imageio.ImageIO;

import justfatlard.pandorical.client.settings.ClientSettings;
import justfatlard.pandorical.settings.Colors;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.game.ClientboundGameEventPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.client.player.ItemActivation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * Each screen overlay setting changes what is drawn: the overlay is put on screen, shot as the game
 * draws it and again with the setting changed, and the two must differ by well more than two shots
 * of the game's own drawing do.
 */
public final class ScreenOverlaysDrawn implements FabricClientGameTest {

	/** Run at the end of every client tick, to hold a state the game would let fade: burning, freezing, a portal. */
	private static volatile Consumer<Minecraft> hold = client -> {};
	private static boolean hooked;
	/** A channel this far apart, out of 255, is a pixel that changed rather than shimmered. */
	private static final int SHARP = 40;

	/** Part of the frame to compare, as fractions of its width and height. */
	private record Region(double left, double top, double right, double bottom) {
		static final Region WHOLE = new Region(0, 0, 1, 1);
	}

	/**
	 * How two frames are told apart: by how many pixels changed sharply, which a small change such as
	 * one hotbar slot survives, or by the mean change, for an overlay that only tints the whole view.
	 */
	private enum Measure { SHARP, MEAN }

	private record Case(String key, String changed, Consumer<ClientGameTestContext> on, Consumer<ClientGameTestContext> off,
			Region region, Measure measure) {
		Case(String key, String changed, Consumer<ClientGameTestContext> on, Consumer<ClientGameTestContext> off) {
			this(key, changed, on, off, Region.WHOLE, Measure.SHARP);
		}

		Case(String key, String changed, Consumer<ClientGameTestContext> on, Consumer<ClientGameTestContext> off, Region region) {
			this(key, changed, on, off, region, Measure.SHARP);
		}
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		if (!hooked) {
			ClientTickEvents.END_CLIENT_TICK.register(client -> {
				if (client.player != null) hold.accept(client);
			});
			hooked = true;
		}
		try (TestSingleplayerContext world = Pictures.world(context, 1L)) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			Pictures.stage(context, server, Pictures.MORNING);
			// Staged as a spectator with the HUD hidden; overlays are drawn for a player with one.
			server.runCommand("gamemode creative @a");
			context.runOnClient(client -> {
				if (client.gui.hud.isHidden()) client.gui.hud.toggle();
			});
			Vec3 eye = server.computeOnServer(s -> connection.getServerPlayer().position());
			Pictures.look(server, eye, eye.add(0.01, 50, 0));
			Pictures.settle(context, connection);

			Consumer<ClientGameTestContext> nothing = c -> {};
			List<Case> cases = List.of(
				// Lowered all the way, the flames leave the band just under the middle of the screen.
				new Case("overlay_fire_lowered", "100", c -> holding(client -> client.player.setRemainingFireTicks(100)), ScreenOverlaysDrawn::letGo,
					new Region(0.1, 0.45, 0.9, 0.62)),
				new Case("overlay_fire_opacity", "0", c -> holding(client -> client.player.setRemainingFireTicks(100)), ScreenOverlaysDrawn::letGo),
				// Creative is out of fire's reach.
				new Case("overlay_fire_hidden_when_immune", "true", c -> holding(client -> client.player.setRemainingFireTicks(100)), ScreenOverlaysDrawn::letGo),
				new Case("overlay_worn_opacity", "0",
					c -> equip(server, connection, EquipmentSlot.HEAD, new ItemStack(Items.CARVED_PUMPKIN)),
					c -> equip(server, connection, EquipmentSlot.HEAD, ItemStack.EMPTY)),
				// Red glass worn tints the view red by the list as shipped, and an empty list leaves it clear.
				new Case("overlay_worn_by_item", "[]",
					c -> equip(server, connection, EquipmentSlot.HEAD, new ItemStack(Items.STAINED_GLASS.red())),
					c -> equip(server, connection, EquipmentSlot.HEAD, ItemStack.EMPTY)),
				new Case("overlay_freezing_opacity", "0", c -> holding(client -> client.player.setTicksFrozen(140)), ScreenOverlaysDrawn::letGo),
				new Case("overlay_portal_opacity", "0", c -> holding(client -> {
					client.player.portalEffectIntensity = 1F;
					client.player.oPortalEffectIntensity = 1F;
				}), ScreenOverlaysDrawn::letGo),
				new Case("overlay_spyglass_background", Colors.format(0xFFFF0000, true), c -> {
					equip(server, connection, EquipmentSlot.MAINHAND, new ItemStack(Items.SPYGLASS));
					holding(client -> {
						if (!client.player.isUsingItem()) client.player.startUsingItem(InteractionHand.MAIN_HAND);
					});
				}, c -> {
					letGo(c);
					c.runOnClient(client -> client.player.stopUsingItem());
					equip(server, connection, EquipmentSlot.MAINHAND, ItemStack.EMPTY);
				}),
				new Case("overlay_spyglass_opacity", "0", c -> {
					equip(server, connection, EquipmentSlot.MAINHAND, new ItemStack(Items.SPYGLASS));
					holding(client -> {
						if (!client.player.isUsingItem()) client.player.startUsingItem(InteractionHand.MAIN_HAND);
					});
				}, c -> {
					letGo(c);
					c.runOnClient(client -> client.player.stopUsingItem());
					equip(server, connection, EquipmentSlot.MAINHAND, ItemStack.EMPTY);
				}),
				new Case("overlay_cooldown_color", Colors.format(0xFFFF0000, true), c -> {
					equip(server, connection, EquipmentSlot.MAINHAND, new ItemStack(Items.ENDER_PEARL));
					holding(client -> client.player.getCooldowns().addCooldown(client.player.getMainHandItem(), 100));
				}, c -> {
					letGo(c);
					equip(server, connection, EquipmentSlot.MAINHAND, ItemStack.EMPTY);
				}),
				new Case("overlay_hand_with_hud_hidden", "true", c -> c.runOnClient(client -> {
					if (!client.gui.hud.isHidden()) client.gui.hud.toggle();
				}), c -> c.runOnClient(client -> {
					if (client.gui.hud.isHidden()) client.gui.hud.toggle();
				})),
				new Case("overlay_hand_while_invisible", "100",
					c -> server.runCommand("effect give @a invisibility infinite 0 true"),
					c -> server.runCommand("effect clear @a")),
				new Case("shield_hidden_until_raised", "true",
					c -> equip(server, connection, EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD)),
					c -> equip(server, connection, EquipmentSlot.OFFHAND, ItemStack.EMPTY)),
				new Case("overlay_in_block_brightness", "100", c -> {
					server.runCommand("execute at @p anchored eyes positioned ^ ^ ^ run setblock ~ ~ ~ minecraft:stone");
					context.waitTicks(5);
				}, c -> server.runCommand("execute at @p anchored eyes positioned ^ ^ ^ run setblock ~ ~ ~ minecraft:air")),
				// Sealed in stone so nothing moves behind the faint overlay: water shows no surface against stone.
				new Case("overlay_water", "false", c -> {
					server.runCommand("execute at @p run fill ~-2 ~-1 ~-2 ~2 ~4 ~2 minecraft:stone");
					server.runCommand("execute at @p run fill ~-1 ~ ~-1 ~1 ~3 ~1 minecraft:water");
					context.waitTicks(10);
				}, c -> server.runCommand("execute at @p run fill ~-2 ~-1 ~-2 ~2 ~4 ~2 minecraft:air"), Region.WHOLE, Measure.MEAN),
				// Held halfway through its pop, where the totem is nearest and largest.
				new Case("overlay_totem_size", "0", c -> holding(client -> {
					ItemActivation pop = client.player.itemActivation();
					pop.activate(new ItemStack(Items.TOTEM_OF_UNDYING), RandomSource.create(1L));
					for (int i = 0; i < ItemActivation.ANIMATION_LENGTH / 2; i++) pop.tick();
				}), c -> {
					letGo(c);
					c.runOnClient(client -> client.player.itemActivation().reset());
				}),
				// Lava a dozen blocks deep overhead: vanilla's creative sight in lava is a block, so the stone
				// lid only shows once the sight reaches past it.
				new Case("overlay_lava_sight", "32", c -> {
					server.runCommand("execute at @p run fill ~-2 ~-1 ~-2 ~2 ~13 ~2 minecraft:stone");
					server.runCommand("execute at @p run fill ~-1 ~ ~-1 ~1 ~12 ~1 minecraft:lava");
					context.waitTicks(10);
				}, c -> {
					server.runCommand("execute at @p run fill ~-2 ~-1 ~-2 ~2 ~13 ~2 minecraft:air");
					letGo(c);
				}, Region.WHOLE, Measure.MEAN),
				// Water twenty blocks deep overhead, seen with night vision: the lid is fogged at vanilla's sight.
				new Case("overlay_water_sight", "400", c -> {
					server.runCommand("effect give @a night_vision infinite 0 true");
					server.runCommand("execute at @p run fill ~-2 ~-1 ~-2 ~2 ~22 ~2 minecraft:stone");
					server.runCommand("execute at @p run fill ~-1 ~ ~-1 ~1 ~21 ~1 minecraft:water");
					context.waitTicks(10);
				}, c -> {
					server.runCommand("execute at @p run fill ~-2 ~-1 ~-2 ~2 ~22 ~2 minecraft:air");
					server.runCommand("effect clear @a");
				}, Region.WHOLE, Measure.MEAN),
				// Powdered snow a dozen blocks deep overhead; in creative it cannot freeze you.
				new Case("overlay_powder_snow_sight", "32", c -> {
					server.runCommand("execute at @p run fill ~-2 ~-1 ~-2 ~2 ~13 ~2 minecraft:stone");
					server.runCommand("execute at @p run fill ~-1 ~ ~-1 ~1 ~12 ~1 minecraft:powder_snow");
					context.waitTicks(10);
				}, c -> {
					server.runCommand("execute at @p run fill ~-2 ~-1 ~-2 ~2 ~13 ~2 minecraft:air");
					letGo(c);
				}, Region.WHOLE, Measure.MEAN),
				new Case("overlay_blindness_strength", "0", c -> {
					server.runCommand("effect give @a blindness infinite 0 true");
					context.waitTicks(5);
				}, c -> server.runCommand("effect clear @a"), Region.WHOLE, Measure.MEAN),
				new Case("overlay_darkness_strength", "0", c -> {
					server.runCommand("effect give @a darkness infinite 0 true");
					context.waitTicks(40);
				}, c -> server.runCommand("effect clear @a"), Region.WHOLE, Measure.MEAN),
				new Case("overlay_totem_held_size", "0",
					c -> equip(server, connection, EquipmentSlot.MAINHAND, new ItemStack(Items.TOTEM_OF_UNDYING)),
					c -> equip(server, connection, EquipmentSlot.MAINHAND, ItemStack.EMPTY))
			);

			List<String> wrong = new ArrayList<>();
			for (Case each : cases) {
				ClientSettings.SettingImpl setting = setting(context, each.key);
				String vanilla = setting.value();
				try {
					each.on.accept(context);
					context.waitTicks(5);
					Path one = shot(context, each.key + "-default");
					Path two = shot(context, each.key + "-default-again");
					offer(context, setting, each.changed);
					Path changed = shot(context, each.key + "-changed");
					Path changedAgain = shot(context, each.key + "-changed-again");
					String said = changes(each.key + " = " + each.changed, one, two, changed, changedAgain, each.region, each.measure);
					if (said != null) wrong.add(said);
				} finally {
					offer(context, setting, vanilla);
					each.off.accept(context);
				}
			}

			// The elder guardian's face lasts a second and a half, so each shot is of a face of its own at the same age.
			ClientSettings.SettingImpl elder = setting(context, "overlay_elder_guardian_scale");
			Path fullSize = elderGuardian(context, server, connection, "elder-guardian-default");
			Path fullAgain = elderGuardian(context, server, connection, "elder-guardian-default-again");
			offer(context, elder, "10");
			Path small = elderGuardian(context, server, connection, "elder-guardian-small");
			Path smallAgain = elderGuardian(context, server, connection, "elder-guardian-small-again");
			offer(context, elder, "100");
			String said = changes("a tenth-size elder guardian", fullSize, fullAgain, small, smallAgain, Region.WHOLE, Measure.SHARP);
			if (said != null) wrong.add(said);

			check(wrong.isEmpty(), String.join("; ", wrong));
		} finally {
			hold = client -> {};
		}
		System.out.println("[pandorical test] PASSED ScreenOverlaysDrawn");
	}

	private static void holding(Consumer<Minecraft> state) {
		hold = state;
	}

	private static void letGo(ClientGameTestContext context) {
		hold = client -> {};
		context.runOnClient(client -> {
			client.player.setRemainingFireTicks(0);
			client.player.setTicksFrozen(0);
			client.player.portalEffectIntensity = 0F;
			client.player.oPortalEffectIntensity = 0F;
		});
	}

	private static void equip(TestServerContext server, TestServerConnection connection, EquipmentSlot slot, ItemStack stack) {
		server.runOnServer(s -> connection.getServerPlayer().setItemSlot(slot, stack.copy()));
		connection.waitForClientboundPackets();
	}

	/** The face an elder guardian's curse shows, sent as the guardian sends it, and shot at its height. */
	private static Path elderGuardian(ClientGameTestContext context, TestServerContext server, TestServerConnection connection, String name) {
		server.runOnServer(s -> connection.getServerPlayer().connection.send(
			new ClientboundGameEventPacket(ClientboundGameEventPacket.GUARDIAN_ELDER_EFFECT, 1F)));
		context.waitTicks(15);
		Path shot = context.takeScreenshot(TestScreenshotOptions.of(name).withSize(Pictures.WIDTH, Pictures.HEIGHT).disableCounterPrefix());
		context.waitTicks(20);
		return shot;
	}

	private static Path shot(ClientGameTestContext context, String name) {
		context.waitTicks(3);
		return context.takeScreenshot(TestScreenshotOptions.of(name).withSize(Pictures.WIDTH, Pictures.HEIGHT).disableCounterPrefix());
	}

	private static ClientSettings.SettingImpl setting(ClientGameTestContext context, String key) {
		return context.computeOnClient(client -> ClientSettings.INSTANCE.groupOf("pandorical")
			.items().stream().filter(item -> item.key.equals(key)).findFirst()
			.orElseThrow(() -> new AssertionError("no client setting " + key)));
	}

	private static void offer(ClientGameTestContext context, ClientSettings.SettingImpl setting, String value) {
		String why = context.computeOnClient(client -> setting.offer(value));
		check(why == null, setting.key + " refused " + value + ": " + why);
	}

	/**
	 * Why the change did not show, or null when it did: the default and changed frames at least twice
	 * as far apart as either pair is from itself. The overlays animate, so two frames of the same
	 * drawing are not alike; the steadier pair is the measure, since a setting that takes an overlay
	 * away leaves nothing there to move.
	 */
	private static String changes(String what, Path one, Path two, Path changed, Path changedAgain, Region region, Measure measure) {
		double noise = Math.min(difference(one, two, region, measure), difference(changed, changedAgain, region, measure));
		double moved = difference(one, changed, region, measure);
		// The least that counts: a couple of dozen sampled pixels, or a mean of a fifth of a level.
		double least = measure == Measure.SHARP ? 0.00005 : 0.2;
		if (moved > 2 * Math.max(noise, least)) return null;
		return what + " changed the frame by " + moved + ", against " + noise + " between two frames of either (" + measure + ")";
	}

	/** The share of a region's pixels that differ sharply in any channel, or the mean channel difference over it. */
	private static double difference(Path a, Path b, Region region, Measure measure) {
		try {
			BufferedImage one = ImageIO.read(a.toFile()), two = ImageIO.read(b.toFile());
			int width = one.getWidth(), height = one.getHeight();
			long total = 0;
			int count = 0;
			for (int x = (int) (region.left * width); x < (int) (region.right * width); x += 2) {
				for (int y = (int) (region.top * height); y < (int) (region.bottom * height); y += 2) {
					int p = one.getRGB(x, y), q = two.getRGB(x, y);
					int most = 0, sum = 0;
					for (int shift = 0; shift <= 16; shift += 8) {
						int apart = Math.abs(((p >> shift) & 0xFF) - ((q >> shift) & 0xFF));
						most = Math.max(most, apart);
						sum += apart;
					}
					if (measure == Measure.MEAN) total += sum;
					else if (most > SHARP) total++;
					count += measure == Measure.MEAN ? 3 : 1;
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
