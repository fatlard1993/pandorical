package justfatlard.pandorical.gametest;

import justfatlard.pandorical.api.DreamApi;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.RealmApi;
import justfatlard.pandorical.api.VisitApi;
import justfatlard.pandorical.dream.Dreams;
import justfatlard.pandorical.settings.SettingsRegistry;
import justfatlard.pandorical.sleep.SleepSpeed;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.NameAndId;
import net.minecraft.world.clock.WorldClock;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/**
 * Dreams, from the roll to the waking: the odds grow with each dreamless night and a night gives one
 * roll; a dream is picked by weight among those switched on with somewhere to land; the pack goes
 * aside on the way in and comes back on waking, keepsakes kept and the dream's own things gone; a
 * death or a fall wakes the dreamer alive; {@code visits().leave(OUTRANKED)} wakes them; a dreamer
 * counts as asleep for the night; and each dream has its settings under Dreams.
 *
 * <p>Each part is checked on its own and every failure reported together, so one broken part does
 * not hide the rest.
 */
public final class DreamsCome implements FabricClientGameTest {
	private static final int FASTEST = 20;

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, "pandorical", session -> {
			List<String> complaints = new ArrayList<>();
			session.onServer(server -> {
				run(server, "gamerule advance_time true");
				run(server, "difficulty peaceful");
			});
			part(session, complaints, "settings", () -> settings(session));
			part(session, complaints, "roll", () -> roll(session));
			part(session, complaints, "pick", () -> pick(session));
			part(session, complaints, "pack", () -> pack(session));
			part(session, complaints, "death", () -> death(session));
			part(session, complaints, "fall", () -> fall(session));
			part(session, complaints, "outranked", () -> outranked(session));
			part(session, complaints, "teleported", () -> teleported(session));
			part(session, complaints, "asleep", () -> asleep(session));
			part(session, complaints, "roaming", () -> roaming(session));
			// Other mods' dreams, switched off for these parts, back as they were for whoever runs next.
			session.onServer(server -> {
				for (DreamApi.Dream dream : PandoricalApi.dreams().all()) reset((SettingsRegistry) PandoricalApi.settings(), session.player(), "dream." + key(dream.id()));
			});
			check(complaints.isEmpty(), String.join("; ", complaints));
			System.out.println("[pandorical-test] dreams come passed");
		});
	}

	private static void part(Smoke.Session session, List<String> complaints, String name, Runnable body) {
		session.onServer(server -> tidy(server, session.player()));
		try {
			body.run();
		} catch (AssertionError e) {
			complaints.add(name + ": " + e.getMessage());
			System.out.println("[pandorical-test] dreams " + name + " FAILED: " + e.getMessage());
		}
		session.waitTicks(2);
		session.onServer(server -> tidy(server, session.player()));
		session.waitTicks(2);
	}

	/** Awake, at home, with nothing, the settings at their defaults, and no nights behind them. */
	private static void tidy(MinecraftServer server, ServerPlayer player) {
		if (player.isDeadOrDying()) server.getPlayerList().respawn(player, false, net.minecraft.world.entity.Entity.RemovalReason.KILLED);
		ServerPlayer now = server.getPlayerList().getPlayer(player.getUUID());
		Dreams.INSTANCE.wakeIfDreaming(now);
		if (now.isSleeping()) now.stopSleeping();
		if (now.level().dimension() != Level.OVERWORLD) {
			now.teleportTo(server.overworld(), 0.5, server.overworld().getMinY() + 100, 0.5, Set.<Relative>of(), 0, 0, true);
		}
		now.removeAttached(Dreams.DRY_SPELL);
		now.removeAttached(Dreams.LAST_ROLLED);
		now.getInventory().clearContent();
		now.inventoryMenu.setCarried(ItemStack.EMPTY);
		now.removeAllEffects();
		now.setGameMode(GameType.SURVIVAL);
		now.setHealth(now.getMaxHealth());
		SettingsRegistry settings = (SettingsRegistry) PandoricalApi.settings();
		for (String key : new String[] {"dreams", "dreamChance", "dreamChanceGrowth"}) reset(settings, now, key);
		List<Identifier> ours = List.of(DreamContent.MEADOW, DreamContent.FOG, DreamContent.SHUT, DreamContent.NOWHERE, DreamContent.WANDER);
		for (Identifier dream : ours) {
			reset(settings, now, "dream." + key(dream));
			reset(settings, now, "dreamWeight." + key(dream));
		}
		// Only this test's dreams in the draw: run beside other mods, their dreams would take picks and weight.
		for (DreamApi.Dream dream : PandoricalApi.dreams().all()) {
			if (!ours.contains(dream.id())) setting(now, "dream." + key(dream.id()), false);
		}
		SleepSpeed.choose(server, false);
	}

	private static void reset(SettingsRegistry settings, ServerPlayer player, String key) {
		SettingsRegistry.SettingImpl<?> setting = settings.find("pandorical", key);
		if (setting != null) setting.reset(player);
	}

	// --- Each dream's settings, under Dreams ---

	private static void settings(Smoke.Session session) {
		onServer(session, server -> {
			ServerPlayer player = session.player();
			SettingsRegistry settings = (SettingsRegistry) PandoricalApi.settings();
			for (String key : new String[] {"dreams", "dreamChance", "dreamChanceGrowth", "dream." + key(DreamContent.MEADOW),
					"dreamWeight." + key(DreamContent.MEADOW), "dream." + key(DreamContent.SHUT)}) {
				SettingsRegistry.SettingImpl<?> setting = settings.find("pandorical", key);
				check(setting != null, "no setting " + key + " on Pandorical's page");
				check("Dreams".equals(setting.sectionTitle()), key + " is under " + setting.sectionTitle() + ", not Dreams");
			}
			SettingsRegistry.SettingImpl<?> meadow = settings.find("pandorical", "dream." + key(DreamContent.MEADOW));
			check(!meadow.visible(player), "a dream's toggle shows while dreams are off");
			setting(player, "dreams", true);
			check(meadow.visible(player), "a dream's toggle does not show with dreams on");
			check(settings.find("pandorical", "dreamWeight." + key(DreamContent.SHUT)).visible(player) == false,
				"a dream switched off shows its weight");
		});
		// From the page's own command, as an op would.
		NameAndId who = fromServer(session, server -> new NameAndId(session.player().getGameProfile()));
		session.onServer(server -> server.getPlayerList().op(who));
		try {
			session.command("/pandorical settings pandorical dreamWeight." + key(DreamContent.MEADOW) + " 40");
		} finally {
			session.onServer(server -> server.getPlayerList().deop(who));
		}
		onServer(session, server -> check(Dreams.INSTANCE.weight(server, PandoricalApi.dreams().byId(DreamContent.MEADOW)) == 40,
			"the meadow's weight did not take from the command: " + Dreams.INSTANCE.weight(server, PandoricalApi.dreams().byId(DreamContent.MEADOW))));
	}

	// --- The roll ---

	private static void roll(Smoke.Session session) {
		BlockPos bed = fromServer(session, server -> {
			run(server, "time set midnight");
			ServerPlayer player = session.player();
			BlockPos foot = player.blockPosition().east(3);
			placeBed(server, foot);
			setting(player, "dreams", true);
			setting(player, "dreamChance", 0);
			setting(player, "dreamChanceGrowth", 0);

			// No chance at all: a dreamless night, counted.
			lieDown(player, foot);
			check(!Dreams.INSTANCE.willDream(player), "dreamt at no chance");
			check(dry(player) == 1, "a dreamless night was not counted: " + dry(player));
			// Up and down again the same night: no second roll.
			player.stopSleeping();
			lieDown(player, foot);
			check(dry(player) == 1, "a second roll the same night: " + dry(player));
			// The next night, another.
			player.stopSleeping();
			player.setAttached(Dreams.LAST_ROLLED, player.level().getGameTime() - Dreams.ROLL_LASTS);
			lieDown(player, foot);
			check(dry(player) == 2, "the next night was not rolled: " + dry(player));
			player.stopSleeping();

			// Fifty more for each of two dreamless nights: certain, at no chance of its own.
			setting(player, "dreamChanceGrowth", 50);
			check(Dreams.INSTANCE.odds(player) == 100, "two dreamless nights at 50 each make odds of " + Dreams.INSTANCE.odds(player));
			player.setAttached(Dreams.LAST_ROLLED, player.level().getGameTime() - Dreams.ROLL_LASTS);
			lieDown(player, foot);
			check(Dreams.INSTANCE.willDream(player), "certain odds did not dream");
			check(dry(player) == 0, "the dry spell outlived a dream: " + dry(player));
			return foot;
		});
		session.waitTicks(Dreams.FALLING_ASLEEP + 10);
		onServer(session, server -> {
			check(PandoricalApi.dreams().dreaming(session.player()), "asleep long enough, they did not dream");
			check(session.player().level().dimension() == DreamContent.DREAM, "the dreamer is not in the dream's world");
		});
	}

	// --- The pick ---

	private static void pick(Smoke.Session session) {
		onServer(session, server -> {
			ServerPlayer player = session.player();
			Map<Identifier, Integer> drawn = draw(player, 2000);
			check(drawn.getOrDefault(DreamContent.SHUT, 0) == 0, "a dream switched off was picked " + drawn.get(DreamContent.SHUT) + " times");
			check(drawn.getOrDefault(DreamContent.NOWHERE, 0) == 0, "a dream with nowhere to land was picked");
			int meadow = drawn.getOrDefault(DreamContent.MEADOW, 0);
			check(meadow >= 400 && meadow <= 600, "weighed 25 against 75, the meadow was picked " + meadow + " times in 2000: " + drawn);

			setting(player, "dream." + key(DreamContent.SHUT), true);
			setting(player, "dream." + key(DreamContent.MEADOW), false);
			drawn = draw(player, 2000);
			check(drawn.getOrDefault(DreamContent.MEADOW, 0) == 0, "the meadow switched off was still picked");
			int shut = drawn.getOrDefault(DreamContent.SHUT, 0);
			check(shut >= 1000 && shut <= 1290, "weighed 100 against 75, the dream switched on was picked " + shut + " times in 2000: " + drawn);
		});
	}

	private static Map<Identifier, Integer> draw(ServerPlayer player, int times) {
		Map<Identifier, Integer> drawn = new HashMap<>();
		Random random = new Random(42);
		for (int i = 0; i < times; i++) {
			Dreams.Choice choice = Dreams.INSTANCE.pick(player, random);
			if (choice != null) drawn.merge(choice.dream().id(), 1, Integer::sum);
		}
		return drawn;
	}

	// --- The pack ---

	private static void pack(Smoke.Session session) {
		onServer(session, server -> {
			ServerPlayer player = session.player();
			DreamContent.heard.clear();
			player.getInventory().setItem(0, new ItemStack(Items.STONE, 5));
			player.getInventory().setItem(5, new ItemStack(Items.EMERALD, 1));
			PandoricalApi.playerInventory().setSlot(player, GateContent.POCKET, 0, new ItemStack(Items.COMPASS));
			player.addEffect(new MobEffectInstance(MobEffects.SPEED, 6000, 1));
			player.setHealth(10F);
			player.getFoodData().setFoodLevel(15);

			check(PandoricalApi.dreams().dreamNow(player, DreamContent.MEADOW), "could not dream the meadow");
			check(player.level().dimension() == DreamContent.DREAM, "not in the dream's world");
			check(PandoricalApi.dreams().dreaming(player, DreamContent.MEADOW), "not dreaming the meadow");
			check(empty(player), "something came into the dream");
			check(PandoricalApi.playerInventory().getSlot(player, GateContent.POCKET, 0).isEmpty(), "an added slot came into the dream");
			check(player.getHealth() == 10F, "the dream healed them: " + player.getHealth());
			check(player.hasEffect(MobEffects.SPEED), "the meadow keeps effects, and took speed");
			MobEffectInstance sight = player.getEffect(MobEffects.NIGHT_VISION);
			check(sight != null && sight.isInfiniteDuration(), "no night vision in a dream that gives it");
			VisitApi.Keeper keeper = PandoricalApi.visits().heldBy(player);
			check(keeper != null && keeper.id().equals(Dreams.KEEPER), "the dreamer is held by " + (keeper == null ? "nobody" : keeper.id()));
			check(PandoricalApi.realms().has(player.level(), RealmApi.Trait.HOLDS_PACK), "the dream's world is not a realm holding the pack");
			check(PandoricalApi.loans().onLoan(player) != null, "a dreamer's pack is not on loan");
			check(DreamContent.heard.contains("arrived"), "the dream was not told they arrived: " + DreamContent.heard);

			// Found in the dream: two emeralds (one on the pointer), some dirt, and a fall's hurt.
			player.getInventory().setItem(3, new ItemStack(Items.EMERALD, 2));
			player.getInventory().setItem(4, new ItemStack(Items.DIRT, 3));
			player.inventoryMenu.setCarried(new ItemStack(Items.EMERALD, 1));
			player.setHealth(3F);
			check(PandoricalApi.dreams().wake(player, DreamApi.Waking.PLAYER), "could not wake");
			check(player.level().dimension() == Level.OVERWORLD, "waking did not leave the dream");
			check(!PandoricalApi.dreams().dreaming(player), "still dreaming after waking");
			check(count(player, Items.STONE) == 5, "the stone did not come home: " + count(player, Items.STONE));
			check(count(player, Items.EMERALD) == 4, "keepsakes did not come home with their own: " + count(player, Items.EMERALD) + " emeralds, not 4");
			check(count(player, Items.DIRT) == 0, "the dream's dirt came home");
			check(Items.COMPASS == PandoricalApi.playerInventory().getSlot(player, GateContent.POCKET, 0).getItem(), "the added slot was not handed back");
			check(player.getHealth() == 10F, "waking did not bring back the health they lay down with: " + player.getHealth());
			check(player.getFoodData().getFoodLevel() == 15, "waking did not bring back their hunger");
			check(player.hasEffect(MobEffects.SPEED), "their own effect did not come back");
			check(!player.hasEffect(MobEffects.NIGHT_VISION), "the dream's night vision came home");
			check(DreamContent.heard.contains("woke PLAYER 3"), "the dream was not told of the waking and its three emeralds: " + DreamContent.heard);
		});
	}

	// --- Waking by death and by falling ---

	private static void death(Smoke.Session session) {
		onServer(session, server -> {
			ServerPlayer player = session.player();
			player.setHealth(12F);
			player.getInventory().setItem(0, new ItemStack(Items.STONE, 5));
			check(PandoricalApi.dreams().dreamNow(player, DreamContent.MEADOW), "could not dream the meadow");
		});
		// Settled first: a player just through a dimension change cannot be hurt until their client catches up.
		session.waitTicks(60);
		onServer(session, server -> {
			ServerPlayer player = session.player();
			player.kill((ServerLevel) player.level());
		});
		session.waitTicks(2);
		onServer(session, server -> {
			ServerPlayer player = server.getPlayerList().getPlayer(session.player().getUUID());
			check(player.isAlive() && !player.isDeadOrDying(), "dying in the dream killed them");
			check(player.level().dimension() == Level.OVERWORLD, "dying in the dream did not wake them");
			check(!PandoricalApi.dreams().dreaming(player), "still dreaming after dying in the dream");
			// Within a point: peaceful heals between the waking and this look.
			check(Math.abs(player.getHealth() - 12F) <= 1F, "dying in the dream changed their health: " + player.getHealth());
			check(count(player, Items.STONE) == 5, "their pack did not come back from a death in the dream");
		});
	}

	private static void fall(Smoke.Session session) {
		onServer(session, server -> {
			ServerPlayer player = session.player();
			player.getInventory().setItem(0, new ItemStack(Items.STONE, 5));
			check(PandoricalApi.dreams().dreamNow(player, DreamContent.MEADOW), "could not dream the meadow");
			ServerLevel dream = player.level();
			player.teleportTo(dream, 0.5, dream.getMinY() - 20, 0.5, Set.<Relative>of(), 0, 0, true);
			// A teleport down is no fall: as far as they would have come from the dream's ground.
			player.fallDistance = 80;
		});
		// Long enough to be standing on the ground at home, which is where a fall would be paid for.
		session.waitTicks(60);
		onServer(session, server -> {
			ServerPlayer player = server.getPlayerList().getPlayer(session.player().getUUID());
			check(player.isAlive(), "falling from the dream killed them");
			check(player.onGround() || player.isSleeping(), "not on the ground at home yet, so the landing is not tested");
			check(player.getHealth() >= player.getMaxHealth(), "the fall from the dream hurt them at home: " + player.getHealth());
			check(!PandoricalApi.dreams().dreaming(player), "falling below the dream did not wake them");
			check(player.level().dimension() == Level.OVERWORLD, "falling below the dream did not bring them home");
			check(count(player, Items.STONE) == 5, "their pack did not come back from the fall");
		});
	}

	// --- Outranked ---

	private static void outranked(Smoke.Session session) {
		onServer(session, server -> {
			ServerPlayer player = session.player();
			DreamContent.heard.clear();
			player.getInventory().setItem(0, new ItemStack(Items.STONE, 5));
			check(PandoricalApi.dreams().dreamNow(player, DreamContent.MEADOW), "could not dream the meadow");
			VisitApi.Result result = PandoricalApi.visits().leave(player, VisitApi.Reason.OUTRANKED);
			check(result == VisitApi.Result.LEFT, "leave(OUTRANKED) gave " + result);
			check(!PandoricalApi.dreams().dreaming(player), "leave(OUTRANKED) did not wake them");
			check(player.level().dimension() == Level.OVERWORLD, "leave(OUTRANKED) did not bring them home");
			check(count(player, Items.STONE) == 5, "their pack did not come back");
			check(DreamContent.heard.contains("woke OUTRANKED 0"), "the dream was not told why they woke: " + DreamContent.heard);
		});
	}

	// --- Out by another mod's teleport ---

	private static void teleported(Smoke.Session session) {
		onServer(session, server -> {
			ServerPlayer player = session.player();
			player.getInventory().setItem(0, new ItemStack(Items.STONE, 5));
			check(PandoricalApi.dreams().dreamNow(player, DreamContent.MEADOW), "could not dream the meadow");
			player.getInventory().setItem(1, new ItemStack(Items.DIRT, 3));
			player.getInventory().setItem(2, new ItemStack(Items.EMERALD, 2));
			check(PandoricalApi.visits().teleportRefusal(player, server.overworld(), player.position()) == null,
				"a dream's edge refused another mod's teleport out: waking is the way out it takes");
			player.teleportTo(server.overworld(), 0.5, server.overworld().getMinY() + 100, 0.5, Set.<Relative>of(), 0, 0, true);
			check(player.level().dimension() == Level.OVERWORLD, "another mod's teleport out of the dream was refused");
			check(!PandoricalApi.dreams().dreaming(player), "teleported out of the dream, still dreaming");
			check(count(player, Items.STONE) == 5, "their pack did not come back");
			check(count(player, Items.DIRT) == 0, "the dream's dirt came out with them");
			check(count(player, Items.EMERALD) == 2, "the keepsakes did not come out with them");
		});
	}

	// --- A dreamer is asleep ---

	private static void asleep(Smoke.Session session) {
		// Alone and dreaming at midnight: the night is skipped as for a sleeper in bed.
		onServer(session, server -> {
			run(server, "time set midnight");
			check(night(server), "midnight is not night: " + server.overworld().getDefaultClockTime());
			check(PandoricalApi.dreams().dreamNow(session.player(), DreamContent.MEADOW), "could not dream the meadow");
		});
		session.waitTicks(10);
		onServer(session, server -> check(!night(server), "a lone dreamer did not sleep the night away: still "
			+ server.overworld().getDefaultClockTime() % 24000));
		onServer(session, server -> tidy(server, session.player()));

		// And the night sped up by sleeping runs as fast as with everyone asleep.
		onServer(session, server -> {
			SleepSpeed.choose(server, true);
			SleepSpeed.chooseFastest(server, FASTEST);
			run(server, "time set midnight");
			check(PandoricalApi.dreams().dreamNow(session.player(), DreamContent.MEADOW), "could not dream the meadow");
		});
		session.waitTicks(10);
		onServer(session, server -> {
			check(rate(server) == FASTEST, "with the lone player dreaming, the night runs " + rate(server) + " times faster, not " + FASTEST);
			check(night(server), "the night sped up by sleeping was skipped instead");
			// Morning, and they dream on.
			run(server, "time set noon");
		});
		session.waitTicks(10);
		onServer(session, server -> {
			check(PandoricalApi.dreams().dreaming(session.player()), "morning woke the dreamer: the scene is wrong");
			check(rate(server) == 1F, "a dreamer still dreaming by day runs the day " + rate(server) + " times faster");
			run(server, "time set midnight");
		});
		session.waitTicks(10);
		onServer(session, server -> check(rate(server) == 1F, "a dreamer since last night runs the next night " + rate(server) + " times faster"));
		onServer(session, server -> tidy(server, session.player()));
		session.waitTicks(5);

		// Off the server while morning came, and back on a later night still dreaming.
		onServer(session, server -> {
			SleepSpeed.choose(server, true);
			SleepSpeed.chooseFastest(server, FASTEST);
			run(server, "time set midnight");
			ServerPlayer player = session.player();
			check(PandoricalApi.dreams().dreamNow(player, DreamContent.MEADOW), "could not dream the meadow");
			player.setAttached(Dreams.LAST_ROLLED, player.level().getGameTime());
		});
		session.waitTicks(10);
		onServer(session, server -> {
			check(rate(server) == FASTEST, "rolled for tonight, a dreamer's night runs " + rate(server) + " times faster, not " + FASTEST);
			session.player().setAttached(Dreams.LAST_ROLLED, session.player().level().getGameTime() - Dreams.ROLL_LASTS);
		});
		session.waitTicks(10);
		onServer(session, server -> check(rate(server) == 1F, "a dreamer rolled for on an earlier night runs this one " + rate(server) + " times faster"));
		onServer(session, server -> tidy(server, session.player()));
		session.waitTicks(5);

		// And with nights skipped, days are not.
		onServer(session, server -> run(server, "time set noon"));
		// The sky goes by the clock a tick behind it.
		session.waitTicks(5);
		onServer(session, server -> {
			check(!server.overworld().isDarkOutside(), "noon is dark: the scene is wrong");
			check(PandoricalApi.dreams().dreamNow(session.player(), DreamContent.MEADOW), "could not dream the meadow by day");
		});
		long before = fromServer(session, server -> server.overworld().getDefaultClockTime());
		session.waitTicks(20);
		onServer(session, server -> {
			long passed = server.overworld().getDefaultClockTime() - before;
			check(passed >= 0 && passed < 200, "a dreamer by day passed " + passed + " ticks of the day in a second");
		});
		onServer(session, server -> tidy(server, session.player()));
		session.waitTicks(5);
	}

	// --- In the waking world ---

	private static void roaming(Smoke.Session session) {
		onServer(session, server -> {
			ServerPlayer player = session.player();
			DreamContent.heard.clear();
			player.getInventory().setItem(0, new ItemStack(Items.STONE, 5));
			double lay = player.getY();
			run(server, "time set noon");
			check(PandoricalApi.dreams().dreamNow(player, DreamContent.WANDER), "could not dream in the waking world");
			check(PandoricalApi.dreams().dreaming(player, DreamContent.WANDER), "not dreaming the wander");
			check(player.level().dimension() == Level.OVERWORLD && player.getY() > lay + 5, "the dream did not take them up: " + player.getY());
			check(count(player, Items.STONE) == 5, "a dream in the waking world took their pack");
			player.getInventory().setItem(1, new ItemStack(Items.DIRT, 3));
			check(PandoricalApi.visits().leave(player, VisitApi.Reason.OUTRANKED) == VisitApi.Result.LEFT, "leave(OUTRANKED) did not wake them");
			check(DreamContent.heard.contains("left OUTRANKED"), "the dream was not asked to let them go: " + DreamContent.heard);
			check(Math.abs(player.getY() - lay) < 1, "not set down where they lay: " + player.getY() + ", not " + lay);
			check(count(player, Items.STONE) == 5 && count(player, Items.DIRT) == 3, "waking in the waking world changed what they carry");

			// Let go by the dream itself: awake where they are.
			check(PandoricalApi.dreams().dreamNow(player, DreamContent.WANDER), "could not dream it again");
			DreamContent.wandering.clear();
			player.setNoGravity(false);
		});
		session.waitTicks(25);
		onServer(session, server -> check(!PandoricalApi.dreams().dreaming(session.player()), "let go by the dream, still dreaming"));

		// Among the level's own players, and still one sleeper, not one asleep and one awake.
		onServer(session, server -> {
			SleepSpeed.choose(server, true);
			SleepSpeed.chooseFastest(server, FASTEST);
			run(server, "time set midnight");
		});
		session.waitTicks(5);
		onServer(session, server -> check(PandoricalApi.dreams().dreamNow(session.player(), DreamContent.WANDER), "could not dream it at night"));
		session.waitTicks(10);
		onServer(session, server -> {
			check(rate(server) == FASTEST, "with the lone player dreaming in the waking world, the night runs " + rate(server) + " times faster, not " + FASTEST);
			run(server, "time set noon");
		});
		session.waitTicks(10);
		onServer(session, server -> check(rate(server) == 1F, "dreaming on by day, the day runs " + rate(server) + " times faster"));
	}

	private static boolean night(MinecraftServer server) {
		long time = server.overworld().getDefaultClockTime() % 24000;
		return time > 13000 && time < 23000;
	}

	private static float rate(MinecraftServer server) {
		Holder<WorldClock> clock = server.overworld().dimensionType().defaultClock().orElseThrow();
		return server.clockManager().getInstance(clock).rate();
	}

	// --- Helpers ---

	private static String key(Identifier dream) {
		return dream.getNamespace() + "." + dream.getPath();
	}

	@SuppressWarnings("unchecked")
	private static <T> void setting(ServerPlayer player, String key, T value) {
		SettingsRegistry.SettingImpl<T> setting = (SettingsRegistry.SettingImpl<T>) ((SettingsRegistry) PandoricalApi.settings()).find("pandorical", key);
		check(setting != null, "no setting " + key);
		setting.set(player, value);
	}

	private static void placeBed(MinecraftServer server, BlockPos foot) {
		BlockState bed = Blocks.BED.pick(DyeColor.RED).defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST);
		server.overworld().setBlockAndUpdate(foot, bed.setValue(BlockStateProperties.BED_PART, BedPart.FOOT));
		server.overworld().setBlockAndUpdate(foot.east(), bed.setValue(BlockStateProperties.BED_PART, BedPart.HEAD));
	}

	private static void lieDown(ServerPlayer player, BlockPos foot) {
		check(player.startSleeping(foot.east()), "the player did not lie down in the bed");
		player.level().updateSleepingPlayerList();
	}

	private static int dry(ServerPlayer player) {
		return player.getAttachedOrElse(Dreams.DRY_SPELL, 0);
	}

	private static boolean empty(ServerPlayer player) {
		Inventory inventory = player.getInventory();
		for (int slot = 0; slot < inventory.getContainerSize(); slot++) if (!inventory.getItem(slot).isEmpty()) return false;
		return player.inventoryMenu.getCarried().isEmpty();
	}

	private static int count(ServerPlayer player, Item item) {
		Inventory inventory = player.getInventory();
		int total = 0;
		for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
			if (inventory.getItem(slot).is(item)) total += inventory.getItem(slot).getCount();
		}
		return total;
	}

	private static void run(MinecraftServer server, String command) {
		server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command);
	}

	private static void onServer(Smoke.Session session, Consumer<MinecraftServer> body) {
		AtomicReference<AssertionError> failure = new AtomicReference<>();
		session.onServer(server -> {
			try {
				body.accept(server);
			} catch (AssertionError e) {
				failure.set(e);
			}
		});
		if (failure.get() != null) throw failure.get();
	}

	private static <T> T fromServer(Smoke.Session session, java.util.function.Function<MinecraftServer, T> body) {
		AtomicReference<T> result = new AtomicReference<>();
		onServer(session, server -> result.set(body.apply(server)));
		return result.get();
	}

	private static void check(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}
}
