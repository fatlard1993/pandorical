package justfatlard.pandorical.gametest;

import justfatlard.pandorical.client.ambience.Ambience;
import justfatlard.pandorical.client.ambience.Expression;
import justfatlard.pandorical.client.ambience.InventorySounds;
import justfatlard.pandorical.client.ambience.Strand;
import justfatlard.pandorical.client.ambience.Strands;
import justfatlard.pandorical.client.ambience.Surroundings;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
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
			session.waitTicks(60);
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
			session.waitTicks(160);
			if (context.computeOnClient(client -> Ambience.beds()).contains("pandorical:wind")) {
				throw new AssertionError("in a zone muting the wind, the wind bed still sounds");
			}
			if (!(context.computeOnClient(client -> Ambience.surroundings().get("hush")) >= 0.79F)) {
				throw new AssertionError("in a zone hushed to 0.8, the hush is " + context.computeOnClient(client -> Ambience.surroundings().get("hush")));
			}
			session.onServer(server -> run(server, "pandorical ambience zone remove quiet"));
			session.waitTicks(80);
			if (!context.computeOnClient(client -> Ambience.beds()).contains("pandorical:wind")) {
				throw new AssertionError("the zone gone, the wind doesn't come back");
			}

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
			session.waitTicks(60);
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
			session.waitTicks(60);
			Surroundings midnight = context.computeOnClient(client -> Ambience.surroundings());
			if (!(midnight.get("daylight") < 0.3F)) throw new AssertionError("at midnight the ambience reads daylight " + midnight.get("daylight"));

			context.runOnClient(client -> offer("ambience", "false"));
			session.waitTicks(5);
			if (context.computeOnClient(client -> Ambience.surroundings()) != Surroundings.NOWHERE) {
				throw new AssertionError("turned off, the ambience still keeps its surroundings");
			}
			System.out.println("[pandorical-test] ambience passed");
		});
	}

	private static void expect(double got, double wanted) {
		if (Math.abs(got - wanted) > 1e-9) throw new AssertionError("expected " + wanted + ", got " + got);
	}

	private static void run(net.minecraft.server.MinecraftServer server, String command) {
		server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command);
	}

	private static void offer(String key, String value) {
		var setting = justfatlard.pandorical.client.settings.ClientSettings.INSTANCE.groupOf("pandorical").items().stream()
			.filter(item -> item.key.equals(key)).findFirst()
			.orElseThrow(() -> new AssertionError("Pandorical's client settings have no " + key));
		String refused = setting.offer(value);
		if (refused != null) throw new AssertionError(key + " refused " + value + ": " + refused);
	}
}
