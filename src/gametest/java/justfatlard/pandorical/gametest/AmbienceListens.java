package justfatlard.pandorical.gametest;

import justfatlard.pandorical.client.ambience.Ambience;
import justfatlard.pandorical.client.ambience.Expression;
import justfatlard.pandorical.client.ambience.InventorySounds;
import justfatlard.pandorical.client.ambience.Strand;
import justfatlard.pandorical.client.ambience.Strands;
import justfatlard.pandorical.client.ambience.Surroundings;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;

/**
 * Richer ambience is off until turned on; its strands load from the resource packs and name only
 * sounds the game has, and their amounts work out and refuse unknown names. On, it looks around,
 * knows noon from midnight, lays a wind bed under an open sky, and knows what the player holds.
 */
public final class AmbienceListens implements FabricClientGameTest {

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, "pandorical", session -> {
			if (context.computeOnClient(client -> Ambience.on())) throw new AssertionError("richer ambience is on by default");

			var strands = context.computeOnClient(client -> Strands.all());
			if (strands.size() < 20) throw new AssertionError("only " + strands.size() + " ambience strands loaded: " + strands);
			// A strand naming anything the loader doesn't know is left out with only a line in the log: every file must load.
			var leftOut = context.computeOnClient(client -> client.getResourceManager()
				.listResources("ambience", file -> file.getPath().endsWith(".json")).keySet().stream()
				.map(file -> file.getNamespace() + ":" + file.getPath().substring("ambience/".length(), file.getPath().length() - ".json".length()))
				.collect(java.util.stream.Collectors.toCollection(java.util.TreeSet::new)));
			for (Strand strand : strands) leftOut.remove(strand.id().toString());
			if (!leftOut.isEmpty()) throw new AssertionError("ambience strands left out when loading, the log says why: " + leftOut);
			for (Strand strand : strands) {
				if (strand.borrows()) continue;
				for (var named : strand.sounds()) {
					if (context.computeOnClient(client -> client.getSoundManager().getSoundEvent(named)) == null) {
						throw new AssertionError("ambience strand " + strand.id() + " names " + named + ", which the game has no sound for");
					}
				}
			}
			expect(Expression.parse("clamp(2 - 3) + (1 < 2 ? 0.5 : 9) * max(2, 4) / 4").at(Surroundings.NOWHERE), 0.5);
			expect(Expression.parse("rain_on(\"#minecraft:leaves\") + rain_on(\"minecraft:water\")").at(Surroundings.NOWHERE), 0.0);
			expect(Expression.parse("place(\"sea\") + place(\"lava\") + opening").at(Surroundings.NOWHERE), 0.0);
			try {
				Expression.parse("place(\"swamp\")");
				throw new AssertionError("a place that isn't one was taken");
			} catch (IllegalArgumentException expected) {
			}
			expect(Expression.parse("framed(\"minecraft:clock\") + approach(\"minecraft:mansion\") + near(\"minecraft:blast_furnace[lit]\")").at(Surroundings.NOWHERE), 0.0);
			var chirp = net.minecraft.resources.Identifier.fromNamespaceAndPath("pandorical-gametest", "chirp");
			Strand composed = context.computeOnClient(client -> Strands.composed(chirp));
			if (composed == null) throw new AssertionError("the composed test chirp was not loaded");
			if (composed.pattern().size() != 2) throw new AssertionError("the composed chirp lost its pattern: " + composed.pattern());
			for (var named : composed.sounds()) {
				if (context.computeOnClient(client -> client.getSoundManager().getSoundEvent(named)) == null) {
					throw new AssertionError("the composed chirp names " + named + ", which the game has no sound for");
				}
			}
			if (!context.computeOnClient(client -> justfatlard.pandorical.client.ambience.Sounding.composed(
				net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.core.Holder.direct(net.minecraft.sounds.SoundEvent.createVariableRangeEvent(chirp)), 1.0F, 1.0F)))) {
				throw new AssertionError("asking the game for a composed sound didn't play it as composed");
			}
			if (context.computeOnClient(client -> InventorySounds.on())) throw new AssertionError("inventory sounds are on by default");
			Strand alarm = strands.stream().filter(strand -> strand.id().toString().equals("pandorical:raid_bell")).findFirst()
				.orElseThrow(() -> new AssertionError("no raid bell strand loaded"));
			if (alarm.subtitle() == null) throw new AssertionError("the raid bell has no subtitle of its own");
			if (context.computeOnClient(client -> Ambience.tune(alarm)) != 1.0) throw new AssertionError("a strand is tuned away from its file's volume by default");
			if (context.computeOnClient(client -> Ambience.musicShare()) != 1.0F) throw new AssertionError("with the ambience off, music is turned down");
			try {
				Expression.parse("forest * nowhere");
				throw new AssertionError("an amount naming nothing the surroundings have was taken");
			} catch (IllegalArgumentException expected) {
			}

			session.onServer(server -> {
				run(server, "weather clear");
				run(server, "time set noon");
			});
			context.runOnClient(client -> offer("ambience", "true"));
			hears(context, session, 60, () -> Ambience.surroundings().is("overworld") && Ambience.surroundings().get("daylight") > 0.8F
				&& Ambience.surroundings().get("open") > 0.5F && Ambience.beds().contains("pandorical:wind"));
			Surroundings noon = context.computeOnClient(client -> Ambience.surroundings());
			if (!noon.is("overworld")) throw new AssertionError("in the overworld the ambience does not know it");
			if (!(noon.get("daylight") > 0.8F)) throw new AssertionError("at noon the ambience reads daylight " + noon.get("daylight"));
			if (!(noon.get("open") > 0.5F)) throw new AssertionError("standing in the open, the ambience reads the sky " + noon.get("open") + " open");
			if (!context.computeOnClient(client -> Ambience.beds()).contains("pandorical:wind")) {
				throw new AssertionError("under an open sky no wind bed is sounding: " + context.computeOnClient(client -> Ambience.beds()));
			}

			// A cliff some way off answers a loud sound: the whole echo, worked out without the sound started.
			session.onServer(server -> run(server, "execute as @a at @s run fill ~20 ~-1 ~-12 ~22 ~12 ~12 minecraft:stone"));
			session.waitTicks(5);
			if (context.computeOnClient(client -> justfatlard.pandorical.client.ambience.Sounding.composed(new net.minecraft.client.resources.sounds.SimpleSoundInstance(
				net.minecraft.sounds.SoundEvents.GENERIC_EXPLODE.value(), net.minecraft.sounds.SoundSource.BLOCKS, 4.0F, 1.0F,
				net.minecraft.client.resources.sounds.SoundInstance.createUnseededRandom(), client.player.blockPosition())))) {
				throw new AssertionError("an explosion was taken for a composed sound");
			}
			session.onServer(server -> run(server, "execute as @a at @s run fill ~20 ~-1 ~-12 ~22 ~12 ~12 minecraft:air"));

			// A zone an operator draws around the player mutes the wind there and hushes nature.
			session.onServer(server -> {
				run(server, "execute as @a at @s run pandorical ambience zone add quiet ~-8 ~-8 ~-8 ~8 ~8 ~8");
				run(server, "pandorical ambience zone mute quiet pandorical:wind");
				run(server, "pandorical ambience zone hush quiet 0.8");
			});
			hears(context, session, 160, () -> !Ambience.beds().contains("pandorical:wind") && Ambience.surroundings().get("hush") >= 0.79F);
			if (context.computeOnClient(client -> Ambience.beds()).contains("pandorical:wind")) {
				throw new AssertionError("in a zone muting the wind, the wind bed still sounds");
			}
			if (!(context.computeOnClient(client -> Ambience.surroundings().get("hush")) >= 0.79F)) {
				throw new AssertionError("in a zone hushed to 0.8, the hush is " + context.computeOnClient(client -> Ambience.surroundings().get("hush")));
			}
			session.onServer(server -> run(server, "pandorical ambience zone remove quiet"));
			hears(context, session, 80, () -> Ambience.beds().contains("pandorical:wind"));
			if (!context.computeOnClient(client -> Ambience.beds()).contains("pandorical:wind")) {
				throw new AssertionError("the zone gone, the wind doesn't come back");
			}

			moods(context, session);
			bustle(context, session);
			farWarnings(context, session);

			session.onServer(server -> run(server, "item replace entity @a weapon.mainhand with minecraft:torch"));
			session.waitTicks(5);
			if (context.computeOnClient(client -> Ambience.surroundings().holding("minecraft:torch")) != 1.0F) {
				throw new AssertionError("with a torch in hand, the ambience does not know it is held");
			}
			if (context.computeOnClient(client -> Ambience.surroundings().holding("minecraft:lantern")) != 0.0F) {
				throw new AssertionError("with a torch in hand, the ambience hears a lantern held");
			}

			// A frame of crying obsidian beside the player, lit: heard as a portal to the nether, weeping.
			session.onServer(server -> {
				run(server, "execute at @a run fill ~2 ~ ~3 ~5 ~4 ~3 minecraft:crying_obsidian");
				run(server, "execute at @a run fill ~3 ~1 ~3 ~4 ~3 ~3 minecraft:nether_portal[axis=x]");
			});
			hears(context, session, 60, () -> Ambience.surroundings().far() != null && Ambience.surroundings().far().is("nether")
				&& Ambience.surroundings().get("weeping") > 0.9F && Ambience.surroundings().get("portal") > 0.5F
				&& Ambience.beds().contains("pandorical:portal_nether_wastes"));
			Surroundings beside = context.computeOnClient(client -> Ambience.surroundings());
			Surroundings past = beside.far();
			if (past == null) throw new AssertionError("beside a lit portal the ambience hears none");
			if (!past.is("nether")) throw new AssertionError("past an overworld portal the ambience does not hear the nether");
			if (!(beside.get("weeping") > 0.9F)) throw new AssertionError("a frame all of crying obsidian weeps only " + beside.get("weeping"));
			if (!(beside.get("portal") > 0.5F)) throw new AssertionError("a portal three blocks off is heard as near as " + beside.get("portal"));
			if (!context.computeOnClient(client -> Ambience.beds()).contains("pandorical:portal_nether_wastes")) {
				throw new AssertionError("beside a nether portal the nether is not heard through it: " + context.computeOnClient(client -> Ambience.beds()));
			}
			session.onServer(server -> run(server, "execute at @a run fill ~2 ~ ~3 ~5 ~4 ~3 minecraft:air"));

			session.onServer(server -> run(server, "time set midnight"));
			hears(context, session, 60, () -> Ambience.surroundings().get("daylight") < 0.3F);
			Surroundings midnight = context.computeOnClient(client -> Ambience.surroundings());
			if (!(midnight.get("daylight") < 0.3F)) throw new AssertionError("at midnight the ambience reads daylight " + midnight.get("daylight"));

			theEnd(context, session);

			context.runOnClient(client -> offer("ambience", "false"));

			inventoryMoves(context, session);
			session.waitTicks(5);
			if (context.computeOnClient(client -> Ambience.surroundings()) != Surroundings.NOWHERE) {
				throw new AssertionError("turned off, the ambience still keeps its surroundings");
			}
			System.out.println("[pandorical-test] ambience passed");
		});
	}

	/** A shared mood sends the rules it names, under the source asked; another takes its place, and none takes it away. */
	private static void moods(ClientGameTestContext context, Smoke.Session session) {
		var ok = new java.util.concurrent.atomic.AtomicBoolean();
		session.onServer(server -> ok.set(justfatlard.pandorical.api.PandoricalApi.setMood(session.player(), "gametest", "tense")));
		if (!ok.get()) throw new AssertionError("Pandorical's tense mood is not loaded: " + justfatlard.pandorical.api.PandoricalApi.moods().keySet());
		session.waitTicks(5);
		expectSent(context, "gametest|hush", 0.7F);
		expectSent(context, "gametest|play:pandorical:wind_howl_low", 1.0F);
		expectSent(context, "gametest|mute:pandorical:birds", 1.0F);
		expectSent(context, "gametest|mute:pandorical:wind", 0.0F);
		session.onServer(server -> justfatlard.pandorical.api.PandoricalApi.setMood(session.player(), "gametest", "pandorical:silent"));
		session.waitTicks(5);
		expectSent(context, "gametest|hush", 1.0F);
		expectSent(context, "gametest|play:pandorical:wind_howl_low", 0.0F);
		expectSent(context, "gametest|mute:pandorical:wind", 1.0F);
		session.onServer(server -> justfatlard.pandorical.api.PandoricalApi.setMood(session.player(), "gametest", null));
		session.waitTicks(5);
		expectSent(context, "gametest|hush", 0.0F);
		expectSent(context, "gametest|mute:pandorical:wind", 0.0F);
		expectSent(context, "gametest|mute:pandorical:birds", 0.0F);

		// A zone set to the silent mood mutes the wind, as the mood says.
		session.onServer(server -> {
			run(server, "execute as @a at @s run pandorical ambience zone add hushed ~-8 ~-8 ~-8 ~8 ~8 ~8");
			run(server, "pandorical ambience zone mood hushed silent");
		});
		hears(context, session, 160, () -> Ambience.sent("zone|mute:pandorical:wind") == 1.0F && !Ambience.beds().contains("pandorical:wind"));
		expectSent(context, "zone|mute:pandorical:wind", 1.0F);
		if (context.computeOnClient(client -> Ambience.beds()).contains("pandorical:wind")) {
			throw new AssertionError("in a zone of the silent mood, the wind bed still sounds");
		}
		session.onServer(server -> run(server, "pandorical ambience zone remove hushed"));
		hears(context, session, 40, () -> Ambience.sent("zone|mute:pandorical:wind") == 0.0F);
		expectSent(context, "zone|mute:pandorical:wind", 0.0F);
	}

	/** Villagers around the player, awake, are heard as a village's murmur; none, and it's still. */
	private static void bustle(ClientGameTestContext context, Smoke.Session session) {
		if (context.computeOnClient(client -> Ambience.amount("pandorical:village_bustle")) != 0.0) {
			throw new AssertionError("with no villagers about, a village bustles: " + context.computeOnClient(client -> Ambience.amount("pandorical:village_bustle")));
		}
		session.onServer(server -> {
			for (int i = 0; i < 9; i++) {
				run(server, "execute at @a run summon minecraft:villager ~" + (4 + i % 3 * 2) + " ~ ~" + (-3 + i / 3 * 3) + " {NoAI:1b,Silent:1b}");
			}
		});
		hears(context, session, 80, () -> Ambience.surroundings().count("minecraft:villager") >= 9 && Ambience.amount("pandorical:village_bustle") > 1.0);
		float counted = context.computeOnClient(client -> Ambience.surroundings().count("minecraft:villager"));
		if (counted < 9) throw new AssertionError("nine villagers beside the player are counted " + counted);
		double busy = context.computeOnClient(client -> Ambience.amount("pandorical:village_bustle"));
		if (!(busy > 1.0)) throw new AssertionError("nine villagers about bustle only " + busy + " a minute");
		session.onServer(server -> run(server, "kill @e[type=minecraft:villager]"));
		hears(context, session, 60, () -> Ambience.amount("pandorical:village_bustle") == 0.0);
		if (context.computeOnClient(client -> Ambience.amount("pandorical:village_bustle")) != 0.0) {
			throw new AssertionError("the villagers gone, the bustle goes on");
		}
	}

	/** A warden 60 blocks off is felt as a far heartbeat while it lives, and not after; one close by is left to the game. */
	private static void farWarnings(ClientGameTestContext context, Smoke.Session session) {
		var heartbeat = net.minecraft.resources.Identifier.withDefaultNamespace("entity.warden.heartbeat");
		var difficulty = new java.util.concurrent.atomic.AtomicReference<String>();
		session.onServer(server -> {
			difficulty.set(server.getWorldData().getDifficulty().getSerializedName());
			run(server, "difficulty normal");
			run(server, "execute at @a run forceload add ~60 ~");
		});
		session.waitTicks(20);
		session.onServer(server -> run(server, "execute at @a run summon minecraft:warden ~60 ~ ~ {NoAI:1b,Silent:1b,PersistenceRequired:1b}"));
		session.waitTicks(2);
		var wardens = new java.util.concurrent.atomic.AtomicInteger();
		session.onServer(server -> wardens.set(session.player().level().getEntities(net.minecraft.world.entity.EntityTypes.WARDEN,
			session.player().getBoundingBox().inflate(100), e -> true).size()));
		if (wardens.get() != 1) throw new AssertionError("the test warden 60 blocks off was not summoned: " + wardens.get());
		int before = context.computeOnClient(client -> Ambience.farHeard(heartbeat));
		hears(context, session, 120, () -> Ambience.farHeard(heartbeat) >= before + 2);
		int during = context.computeOnClient(client -> Ambience.farHeard(heartbeat));
		if (during < before + 2) throw new AssertionError("a warden 60 blocks off sent " + (during - before) + " far heartbeats in six seconds");
		session.onServer(server -> run(server, "kill @e[type=minecraft:warden]"));
		session.waitTicks(20);
		int gone = context.computeOnClient(client -> Ambience.farHeard(heartbeat));
		session.waitTicks(120);
		if (context.computeOnClient(client -> Ambience.farHeard(heartbeat)) != gone) throw new AssertionError("the warden dead, its heartbeat still comes");

		session.onServer(server -> run(server, "execute at @a run summon minecraft:warden ~8 ~ ~ {NoAI:1b,Silent:1b,PersistenceRequired:1b}"));
		session.waitTicks(100);
		if (context.computeOnClient(client -> Ambience.farHeard(heartbeat)) != gone) throw new AssertionError("a warden within earshot is sent as a far heartbeat too");
		session.onServer(server -> {
			run(server, "kill @e[type=minecraft:warden]");
			run(server, "execute at @a run forceload remove ~60 ~");
			run(server, "difficulty " + difficulty.get());
		});
		session.waitTicks(5);
	}

	/** The End's own strands. */
	private static final String[] END_EVERYWHERE = {"pandorical:end_drone", "pandorical:end_void_deep", "pandorical:end_void_gusts", "pandorical:end_tones"};
	/** Each from one thing standing in the End. */
	private static final String[] END_THINGS = {"pandorical:end_chorus_creak", "pandorical:end_chorus_pop", "pandorical:end_gateway_hum",
		"pandorical:end_exit_portal", "pandorical:end_crystal_ring", "pandorical:end_murmur", "pandorical:end_shimmer"};
	/** An end city's, heard only inside one. */
	private static final String[] END_CITY = {"pandorical:end_city_hollow", "pandorical:end_city_settling", "pandorical:end_city_chime"};

	/**
	 * The End sounds of itself, the void beneath deeper with no land under foot than on an island;
	 * endermen, chorus, a gateway, a crystal and the exit portal each from itself; an end city only
	 * inside one, and its approach only outside it. None of it in the overworld.
	 */
	private static void theEnd(ClientGameTestContext context, Smoke.Session session) {
		for (String id : END_EVERYWHERE) expectAmount(context, id, false, "in the overworld");
		for (String id : END_CITY) expectAmount(context, id, false, "in the overworld");

		var difficulty = new java.util.concurrent.atomic.AtomicReference<String>();
		var home = new java.util.concurrent.atomic.AtomicReference<net.minecraft.world.phys.Vec3>();
		session.onServer(server -> {
			difficulty.set(server.getWorldData().getDifficulty().getSerializedName());
			home.set(session.player().position());
			run(server, "difficulty normal");
			// Far out over the void between the main island and the outer ones, where nothing generates.
			run(server, "execute in minecraft:the_end run forceload add -32 568 32 632");
		});
		session.waitTicks(40);
		session.onServer(server -> {
			run(server, "execute in minecraft:the_end run fill -2 63 598 2 63 602 minecraft:end_stone");
			run(server, "execute in minecraft:the_end run tp @a 0.5 64 600.5 0 0");
		});
		hears(context, session, 100, () -> Ambience.surroundings().is("end") && amounts(END_EVERYWHERE, true) && amounts(END_CITY, false)
			&& Ambience.beds().contains("pandorical:end_drone") && Ambience.amount("pandorical:end_void_deep") > 0.8);
		Surroundings floating = context.computeOnClient(client -> Ambience.surroundings());
		if (!floating.is("end")) throw new AssertionError("in the End the ambience does not know it");
		for (String id : END_EVERYWHERE) expectAmount(context, id, true, "in the End");
		for (String id : END_CITY) expectAmount(context, id, false, "in the End outside any city");
		if (!context.computeOnClient(client -> Ambience.beds()).contains("pandorical:end_drone")) {
			throw new AssertionError("in the End its hum is not sounding: " + context.computeOnClient(client -> Ambience.beds()));
		}
		double overVoid = context.computeOnClient(client -> Ambience.amount("pandorical:end_void_deep"));
		if (!(overVoid > 0.8)) throw new AssertionError("on a ledge over the void, the void beneath is only " + overVoid
			+ " (altitude " + floating.get("altitude") + ", open " + floating.get("open") + ")");

		// Land beneath: an island quiets the void.
		session.onServer(server -> run(server, "execute in minecraft:the_end run fill -14 56 586 14 63 614 minecraft:end_stone"));
		hears(context, session, 60, () -> Ambience.amount("pandorical:end_void_deep") < 0.2);
		double onLand = context.computeOnClient(client -> Ambience.amount("pandorical:end_void_deep"));
		if (!(onLand < 0.2)) throw new AssertionError("on an island the void beneath is still " + onLand);

		// Each thing in the End heard from itself.
		session.onServer(server -> {
			run(server, "execute in minecraft:the_end run setblock 3 64 602 minecraft:chorus_plant");
			run(server, "execute in minecraft:the_end run setblock -3 64 602 minecraft:chorus_flower");
			run(server, "execute in minecraft:the_end run setblock 0 70 594 minecraft:end_gateway");
			run(server, "execute in minecraft:the_end run setblock 5 63 596 minecraft:end_portal");
			run(server, "execute in minecraft:the_end run summon minecraft:end_crystal -5 64 597 {ShowBottom:0b}");
			for (int i = 0; i < 3; i++) {
				run(server, "execute in minecraft:the_end run summon minecraft:enderman " + (-6 + i * 6) + " 64 608 {NoAI:1b,Silent:1b,NoGravity:1b,PersistenceRequired:1b}");
			}
		});
		hears(context, session, 80, () -> amounts(END_THINGS, true) && Ambience.beds().contains("pandorical:end_gateway_hum"));
		for (String id : END_THINGS) {
			expectAmount(context, id, true, "beside what it sounds from in the End");
		}
		if (!context.computeOnClient(client -> Ambience.beds()).contains("pandorical:end_gateway_hum")) {
			throw new AssertionError("beside an end gateway it does not hum: " + context.computeOnClient(client -> Ambience.beds()));
		}

		// An end city, as the server tells it: seen from afar, then stood in.
		session.onServer(server -> justfatlard.pandorical.api.PandoricalApi.setAmbience(session.player(), "approach:minecraft:end_city", 0.8F));
		session.waitTicks(10);
		expectAmount(context, "pandorical:approach_end_city", true, "approaching an end city");
		for (String id : END_CITY) expectAmount(context, id, false, "approaching an end city, not yet in it");
		session.onServer(server -> justfatlard.pandorical.api.PandoricalApi.setAmbience(session.player(), "structure:minecraft:end_city", 1.0F));
		session.waitTicks(10);
		for (String id : END_CITY) expectAmount(context, id, true, "inside an end city");
		expectAmount(context, "pandorical:approach_end_city", false, "inside the end city it was approaching");
		session.onServer(server -> {
			justfatlard.pandorical.api.PandoricalApi.setAmbience(session.player(), "structure:minecraft:end_city", 0.0F);
			justfatlard.pandorical.api.PandoricalApi.setAmbience(session.player(), "approach:minecraft:end_city", 0.0F);
		});
		session.waitTicks(10);
		for (String id : END_CITY) expectAmount(context, id, false, "the end city left");

		session.onServer(server -> {
			run(server, "execute in minecraft:the_end run kill @e[type=minecraft:enderman]");
			run(server, "execute in minecraft:the_end run kill @e[type=minecraft:end_crystal]");
			var back = home.get();
			run(server, "execute in minecraft:overworld run tp @a " + back.x + " " + back.y + " " + back.z);
			run(server, "execute in minecraft:the_end run forceload remove -32 568 32 632");
			run(server, "difficulty " + difficulty.get());
		});
		hears(context, session, 60, () -> amounts(END_EVERYWHERE, false));
		for (String id : END_EVERYWHERE) expectAmount(context, id, false, "back in the overworld");
	}

	/**
	 * Goes on once the client hears {@code so}, or after {@code most} ticks: what follows says what is missing.
	 * Only for what is to come. What is to stay away has to be given its whole time.
	 */
	private static void hears(ClientGameTestContext context, Smoke.Session session, int most, java.util.function.BooleanSupplier so) {
		for (int waited = 0; waited < most && !context.computeOnClient(client -> so.getAsBoolean()); waited += 2) session.waitTicks(2);
	}

	private static boolean amounts(String[] strands, boolean sounding) {
		return java.util.Arrays.stream(strands).allMatch(id -> Ambience.amount(id) > 0.0 == sounding);
	}

	private static void expectAmount(ClientGameTestContext context, String strand, boolean sounding, String where) {
		double amount = context.computeOnClient(client -> Ambience.amount(strand));
		if (sounding != amount > 0.0) {
			throw new AssertionError(strand + (sounding ? " is silent " : " sounds " + amount + " ") + where);
		}
	}

	private static void expectSent(ClientGameTestContext context, String name, float wanted) {
		float got = context.computeOnClient(client -> Ambience.sent(name));
		if (Math.abs(got - wanted) > 1e-4) throw new AssertionError("the server value " + name + " is " + got + ", not " + wanted);
	}

	private static void expect(double got, double wanted) {
		if (Math.abs(got - wanted) > 1e-9) throw new AssertionError("expected " + wanted + ", got " + got);
	}

	private static void run(net.minecraft.server.MinecraftServer server, String command) {
		server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command);
	}

	/**
	 * Items a screen's button moves, as Chest Utils' sort and dump move them with no slot clicked, tap;
	 * items moved by nobody here (a furnace smelting, a hopper draining the chest, anything the server
	 * changes unasked) do not, nor does a screen opening.
	 */
	private static void inventoryMoves(ClientGameTestContext context, Smoke.Session session) {
		context.runOnClient(client -> offer("inventory_sounds", "true"));
		int start = context.computeOnClient(client -> InventorySounds.taps());
		session.onServer(server -> {
			var player = server.getPlayerList().getPlayers().getFirst();
			var level = player.level();
			BlockPos at = player.blockPosition().offset(3, 0, 0);
			level.setBlockAndUpdate(at, Blocks.BLAST_FURNACE.defaultBlockState());
			var furnace = (AbstractFurnaceBlockEntity) level.getBlockEntity(at);
			furnace.setItem(0, new ItemStack(Items.RAW_IRON, 4));
			furnace.setItem(1, new ItemStack(Items.COAL, 4));
			player.openMenu(furnace);
		});
		// A blast furnace takes five seconds an ingot: one smelted, with its fuel lit, and the screen open
		session.waitTicks(130);
		int smelted = context.computeOnClient(client -> InventorySounds.taps());
		if (smelted != start) throw new AssertionError("a furnace smelting with its screen open made " + (smelted - start) + " inventory sounds");

		session.onServer(server -> {
			var player = server.getPlayerList().getPlayers().getFirst();
			var level = player.level();
			BlockPos at = player.blockPosition().offset(3, 0, 0);
			level.setBlockAndUpdate(at, Blocks.HOPPER.defaultBlockState());
			level.setBlockAndUpdate(at.above(), Blocks.CHEST.defaultBlockState());
			var chest = (ChestBlockEntity) level.getBlockEntity(at.above());
			chest.setItem(0, new ItemStack(Items.DIRT, 16));
			player.openMenu(chest);
		});
		session.waitTicks(40);
		int drained = context.computeOnClient(client -> InventorySounds.taps());
		if (drained != smelted) throw new AssertionError("a hopper draining an open chest made " + (drained - smelted) + " inventory sounds");

		// The hopper gone, a button pressed: its move, done on the server, taps
		session.onServer(server -> {
			var player = server.getPlayerList().getPlayers().getFirst();
			player.level().setBlockAndUpdate(player.blockPosition().offset(3, 0, 0), Blocks.STONE.defaultBlockState());
		});
		session.waitTicks(5);
		int before = context.computeOnClient(client -> InventorySounds.taps());
		context.runOnClient(client -> InventorySounds.pressed());
		session.onServer(server -> {
			var player = server.getPlayerList().getPlayers().getFirst();
			var chest = (ChestBlockEntity) player.level().getBlockEntity(player.blockPosition().offset(3, 1, 0));
			chest.setItem(5, new ItemStack(Items.IRON_INGOT, 12));
		});
		session.waitTicks(10);
		if (context.computeOnClient(client -> InventorySounds.taps()) == before) {
			throw new AssertionError("ingots a pressed button moved into the open chest made no inventory sound");
		}

		session.onServer(server -> {
			var player = server.getPlayerList().getPlayers().getFirst();
			player.closeContainer();
			BlockPos at = player.blockPosition().offset(3, 0, 0);
			player.level().setBlockAndUpdate(at.above(), Blocks.AIR.defaultBlockState());
			player.level().setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
		});
		context.runOnClient(client -> offer("inventory_sounds", "false"));
	}

	private static void offer(String key, String value) {
		var setting = justfatlard.pandorical.client.settings.ClientSettings.INSTANCE.groupOf("pandorical").items().stream()
			.filter(item -> item.key.equals(key)).findFirst()
			.orElseThrow(() -> new AssertionError("Pandorical's client settings have no " + key));
		String refused = setting.offer(value);
		if (refused != null) throw new AssertionError(key + " refused " + value + ": " + refused);
	}
}
