package justfatlard.pandorical.gametest;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Predicate;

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
import net.minecraft.client.player.LocalPlayer;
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
	/** The player's distortion setting, put back after the portal case holds it at none. */
	private static double distortion = 1.0;
	/** A channel this far apart, out of 255, is a pixel that changed rather than shimmered. */
	private static final int SHARP = 40;
	/** Half a picture's size each way and every pixel read: as many points as every other one of a whole picture, in a quarter of the writing and reading. */
	private static final int WIDTH = Pictures.WIDTH / 2, HEIGHT = Pictures.HEIGHT / 2;

	/** Part of the frame to compare, as fractions of its width and height. */
	private record Region(double left, double top, double right, double bottom) {
		static final Region WHOLE = new Region(0, 0, 1, 1);
	}

	/**
	 * How two frames are told apart: by how many pixels changed sharply, which a small change such as
	 * one hotbar slot survives; by the mean change, for an overlay that only tints the whole view; or
	 * by how far the frame's average colour moved, for an overlay whose own texture animates, which
	 * shifts its pixels from frame to frame but not the colour it lays over the view.
	 */
	private enum Measure { SHARP, MEAN, TINT }

	/**
	 * One setting, shot with its overlay on screen. A case with a {@code ready} test first waits for
	 * the client to say the overlay is due, then holds the textures' animation still on a frame that
	 * shows the overlay in the case's region, against frames shot before it was put on, and shoots
	 * all four frames on that one frame of the animation.
	 */
	private record Case(String key, String changed, Consumer<ClientGameTestContext> on, Consumer<ClientGameTestContext> off,
			Region region, Measure measure, Predicate<Minecraft> ready) {
		Case(String key, String changed, Consumer<ClientGameTestContext> on, Consumer<ClientGameTestContext> off) {
			this(key, changed, on, off, Region.WHOLE, Measure.SHARP, null);
		}

		Case(String key, String changed, Consumer<ClientGameTestContext> on, Consumer<ClientGameTestContext> off, Region region) {
			this(key, changed, on, off, region, Measure.SHARP, null);
		}

		Case(String key, String changed, Consumer<ClientGameTestContext> on, Consumer<ClientGameTestContext> off, Region region, Measure measure) {
			this(key, changed, on, off, region, measure, null);
		}
	}

	/**
	 * When the game draws the flames over the view: a first-person player, not a spectator, burning.
	 * The client's own fire never lasts: Entity.baseTick puts out every client-side entity each tick,
	 * and a creative player's fire is capped at one tick, so the flames are only there because
	 * {@link #hold} lights them again at the end of each tick and {@link #shot} just before the shot.
	 *
	 * <p>The flames themselves are a texture of 32 frames, one a tick, whose tips rise and fall by
	 * nearly half the screen: in a low frame no flame reaches the band that lowering them empties,
	 * and two shots each landing on one leave nothing for the setting to change. So the frames are
	 * shot with the animation held on one that is seen to reach it ({@link #onScreen}).
	 */
	private static final Predicate<Minecraft> BURNING = client -> client.player.isOnFire()
		&& !client.player.isSpectator() && client.options.getCameraType().isFirstPerson();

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
					new Region(0.1, 0.45, 0.9, 0.62), Measure.SHARP, BURNING),
				new Case("overlay_fire_opacity", "0", c -> holding(client -> client.player.setRemainingFireTicks(100)), ScreenOverlaysDrawn::letGo,
					Region.WHOLE, Measure.SHARP, BURNING),
				// Creative is out of fire's reach.
				new Case("overlay_fire_hidden_when_immune", "true", c -> holding(client -> client.player.setRemainingFireTicks(100)), ScreenOverlaysDrawn::letGo,
					Region.WHOLE, Measure.SHARP, BURNING),
				new Case("overlay_worn_opacity", "0",
					c -> equip(server, connection, EquipmentSlot.HEAD, new ItemStack(Items.CARVED_PUMPKIN)),
					c -> equip(server, connection, EquipmentSlot.HEAD, ItemStack.EMPTY)),
				// Red glass worn tints the view red by the list as shipped, and an empty list leaves it clear.
				new Case("overlay_worn_by_item", "[]",
					c -> equip(server, connection, EquipmentSlot.HEAD, new ItemStack(Items.STAINED_GLASS.red())),
					c -> equip(server, connection, EquipmentSlot.HEAD, ItemStack.EMPTY)),
				new Case("overlay_freezing_opacity", "0", c -> holding(client -> client.player.setTicksFrozen(140)), ScreenOverlaysDrawn::letGo),
				// A portal also warps the world behind the swirl, by the distortion setting, and whatever
				// stands in view (the spawn is sometimes under a tree) moves with it in every frame, with
				// the swirl or without: set to none, it holds the world still and leaves the swirl alone.
				// The swirl itself animates, so two frames of it differ pixel by pixel; the purple it lays
				// over the view does not, and opacity 0 takes all of that purple away.
				new Case("overlay_portal_opacity", "0", c -> {
					c.runOnClient(client -> {
						distortion = client.options.screenEffectScale().get();
						client.options.screenEffectScale().set(0.0);
					});
					holding(client -> {
						client.player.portalEffectIntensity = 1F;
						client.player.oPortalEffectIntensity = 1F;
					});
				}, c -> {
					letGo(c);
					c.runOnClient(client -> client.options.screenEffectScale().set(distortion));
				}, Region.WHOLE, Measure.TINT),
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
				}, new Region(0.2, 0.75, 0.8, 1)),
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
				// Stone on every side too: out of a single block the game pushes you, and the view is of the sky.
				new Case("overlay_in_block_brightness", "100", c -> {
					server.runCommand("execute at @p run fill ~-2 ~-1 ~-2 ~2 ~3 ~2 minecraft:stone");
					context.waitTicks(5);
					context.runOnClient(client -> check(client.player.isInWall(), "the player is not inside the stone, so nothing of it is drawn"));
				}, c -> server.runCommand("execute at @p run fill ~-2 ~-1 ~-2 ~2 ~3 ~2 minecraft:air")),
				// Sealed in stone so nothing moves behind the faint overlay: water shows no surface against stone.
				// With night vision, or there is next to no light for it to darken, and with eyes long used to
				// water: they take half a minute to get so, and the view brightens by more than it all the while.
				new Case("overlay_water", "false", c -> {
					server.runCommand("effect give @a night_vision infinite 0 true");
					server.runCommand("execute at @p run fill ~-2 ~-1 ~-2 ~2 ~4 ~2 minecraft:stone");
					server.runCommand("execute at @p run fill ~-1 ~ ~-1 ~1 ~3 ~1 minecraft:water");
					holding(client -> usedToWater(client.player));
					context.waitTicks(10);
				}, c -> {
					letGo(c);
					server.runCommand("execute at @p run fill ~-2 ~-1 ~-2 ~2 ~4 ~2 minecraft:air");
					server.runCommand("effect clear @a");
				}, Region.WHOLE, Measure.MEAN),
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
				READ.clear();
				try {
					Path bare = each.ready == null ? null : shot(context, each.key + "-bare");
					Path bareAgain = each.ready == null ? null : shot(context, each.key + "-bare-again");
					each.on.accept(context);
					context.waitTicks(5);
					if (each.ready != null) {
						String unseen = onScreen(context, each, bare, bareAgain);
						if (unseen != null) {
							wrong.add(unseen);
							continue;
						}
					}
					Path one = shot(context, each.key + "-default");
					offer(context, setting, each.changed);
					Path changed = shot(context, each.key + "-changed");
					Path changedAgain = shot(context, each.key + "-changed-again");
					offer(context, setting, vanilla);
					Path two = shot(context, each.key + "-default-again");
					String said = changes(each.key + " = " + each.changed, one, two, changed, changedAgain, each.region, each.measure);
					if (said != null) wrong.add(said);
				} finally {
					offer(context, setting, vanilla);
					if (each.ready != null) context.runOnClient(client -> {
						if (client.level != null) client.level.tickRateManager().setFrozen(false);
					});
					each.off.accept(context);
				}
			}

			// The elder guardian's face lasts a second and a half, so each shot is of a face of its own at the same age.
			READ.clear();
			ClientSettings.SettingImpl elder = setting(context, "overlay_elder_guardian_scale");
			Path fullSize = elderGuardian(context, server, connection, "elder-guardian-default");
			offer(context, elder, "10");
			Path small = elderGuardian(context, server, connection, "elder-guardian-small");
			Path smallAgain = elderGuardian(context, server, connection, "elder-guardian-small-again");
			offer(context, elder, "100");
			Path fullAgain = elderGuardian(context, server, connection, "elder-guardian-default-again");
			String said = changes("a tenth-size elder guardian", fullSize, fullAgain, small, smallAgain, Region.WHOLE, Measure.SHARP);
			if (said != null) wrong.add(said);

			check(wrong.isEmpty(), String.join("; ", wrong));
		} finally {
			hold = client -> {};
			READ.clear();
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

	private static void usedToWater(LocalPlayer player) {
		try {
			Field time = LocalPlayer.class.getDeclaredField("waterVisionTime");
			time.setAccessible(true);
			time.setInt(player, 600);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("the player's eyes could not be got used to water", e);
		}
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
		context.runOnClient(ScreenOverlaysDrawn::clear);
		Path shot = context.takeScreenshot(TestScreenshotOptions.of(name).withSize(WIDTH, HEIGHT).disableCounterPrefix());
		context.waitTicks(20);
		return shot;
	}

	/**
	 * Why the overlay never showed, or null once it has, held still: waits for the client to say it
	 * is due, then freezes the client's level clock, which is all that turns the textures' animation
	 * (Minecraft.runTick cycles the atlases only while the level runs normally; the player still ticks
	 * and is still held), and steps the animation a frame at a time until a frame differs from
	 * {@code bare}, shot before the overlay was put on, by more than the two frames shot then differ.
	 * Any setting under test is still at its default here; the caller unfreezes.
	 */
	private static String onScreen(ClientGameTestContext context, Case each, Path bare, Path bareAgain) {
		int waited = 0;
		while (!context.computeOnClient(client -> client.player != null && each.ready.test(client))) {
			if (waited >= READY_TICKS) return each.key + ": the client never reached the state that draws the overlay";
			context.waitTicks(1);
			waited++;
		}
		context.runOnClient(client -> client.level.tickRateManager().setFrozen(true));
		context.waitTicks(2);
		if (context.computeOnClient(client -> client.level.tickRateManager().runsNormally())) {
			return each.key + ": the client's level clock would not stop, to hold the overlay's animation still";
		}
		double noise = difference(bare, bareAgain, each.region, each.measure);
		double least = each.measure == Measure.SHARP ? 0.00005 : 0.2;
		double shown = 0;
		for (int frame = 0; frame < ANIMATION_FRAMES; frame++) {
			shown = difference(bare, shot(context, each.key + "-shown"), each.region, each.measure);
			if (shown > 2 * Math.max(noise, least)) {
				if (frame > 0) System.out.println("[pandorical test] " + each.key + ": overlay on screen " + frame + " animation frames on");
				return null;
			}
			context.runOnClient(client -> client.getAtlasManager().tick());
		}
		return each.key + ": the overlay never came on screen in any frame of its animation (" + shown
			+ " from a frame without it, against " + noise + ")";
	}

	/** Ticks to wait for the client to reach an overlay's state. */
	private static final int READY_TICKS = 200;
	/** Animation frames to step through looking for one that shows the overlay: two turns of the flames' 32. */
	private static final int ANIMATION_FRAMES = 64;

	/** What the game says of this test's own commands and items slides in and out over the frames being compared. */
	private static void clear(Minecraft client) {
		client.gui.hud.getChat().clearMessages(false);
		client.gui.toastManager().clear();
	}

	private static Path shot(ClientGameTestContext context, String name) {
		context.waitTicks(3);
		// Hold the state once more just before the frame is drawn, in the same client turn as the shot,
		// so no tick of the client's own can come between and wear it off.
		context.runOnClient(client -> {
			if (client.player != null) hold.accept(client);
			clear(client);
			// Bubbles drift by. The elder guardian's face is a particle too, and is not shot here.
			client.particleEngine.clearParticles();
		});
		Path taken = context.takeScreenshot(TestScreenshotOptions.of(name).withSize(WIDTH, HEIGHT).disableCounterPrefix());
		READ.remove(taken);
		return taken;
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
	 * as far apart as either pair is from itself. {@code one} is from before the change and {@code two}
	 * from after it was taken back, and both must differ: a spyglass still opening in the first frame
	 * has moved by the next, setting or none. The overlays animate, so two frames of the same
	 * drawing are not alike; the steadier pair is the measure, since a setting that takes an overlay
	 * away leaves nothing there to move.
	 */
	private static String changes(String what, Path one, Path two, Path changed, Path changedAgain, Region region, Measure measure) {
		double noise = Math.min(difference(one, two, region, measure), difference(changed, changedAgain, region, measure));
		double moved = Math.min(difference(one, changed, region, measure), difference(two, changedAgain, region, measure));
		if (measure == Measure.TINT) {
			// A tint belongs to the whole drawing, not to one frame of its animation: every frame with
			// it is told from every frame without it, by twice what the livelier pair moves on its own.
			noise = Math.max(difference(one, two, region, measure), difference(changed, changedAgain, region, measure));
			moved = Math.min(Math.min(moved, difference(one, changedAgain, region, measure)),
				Math.min(difference(two, changed, region, measure), difference(two, changedAgain, region, measure)));
		}
		// The least that counts: a couple of dozen sampled pixels, or a mean (or tint) of a fifth of a level.
		double least = measure == Measure.SHARP ? 0.00005 : 0.2;
		if (moved > 2 * Math.max(noise, least)) return null;
		return what + " changed the frame by " + moved + ", against " + noise + " between two frames of either (" + measure + ")";
	}

	/**
	 * The share of a region's pixels that differ sharply in any channel, the mean channel difference
	 * over it, or how far apart the region's average colours are, per channel.
	 */
	private static double difference(Path a, Path b, Region region, Measure measure) {
		BufferedImage one = READ.computeIfAbsent(a, ScreenOverlaysDrawn::read), two = READ.computeIfAbsent(b, ScreenOverlaysDrawn::read);
		int width = one.getWidth(), height = one.getHeight();
		long total = 0;
		int count = 0;
		long[] tint = new long[3];
		for (int x = (int) (region.left * width); x < (int) (region.right * width); x++) {
			for (int y = (int) (region.top * height); y < (int) (region.bottom * height); y++) {
				int p = one.getRGB(x, y), q = two.getRGB(x, y);
				int most = 0, sum = 0;
				for (int shift = 0; shift <= 16; shift += 8) {
					int apart = Math.abs(((p >> shift) & 0xFF) - ((q >> shift) & 0xFF));
					most = Math.max(most, apart);
					sum += apart;
					tint[shift / 8] += ((p >> shift) & 0xFF) - ((q >> shift) & 0xFF);
				}
				if (measure == Measure.MEAN) total += sum;
				else if (most > SHARP) total++;
				count += measure == Measure.MEAN ? 3 : 1;
			}
		}
		if (measure == Measure.TINT) return (double) (Math.abs(tint[0]) + Math.abs(tint[1]) + Math.abs(tint[2])) / (3.0 * count);
		return (double) total / count;
	}

	/** Each frame is compared with several others. One shot again under its name is taken out first. */
	private static final Map<Path, BufferedImage> READ = new HashMap<>();

	private static BufferedImage read(Path shot) {
		try {
			return ImageIO.read(shot.toFile());
		} catch (IOException e) {
			throw new AssertionError("could not read the shots", e);
		}
	}

	private static void check(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}
}
