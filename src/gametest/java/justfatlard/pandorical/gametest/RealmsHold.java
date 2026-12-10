package justfatlard.pandorical.gametest;

import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.RealmApi;
import justfatlard.pandorical.api.SideTripApi;
import justfatlard.pandorical.api.VisitApi;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.commands.CommandSource;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Realms are known by kind, visits end by their own way out, and a doors-only realm's edge holds.
 *
 * <p>The nether stands in for a mod's closed world while the test runs, and only then: every realm
 * and keeper here answers no the moment it is over, since none of them can be taken back and the
 * tests after this one cross into the nether through portals of their own.
 */
public final class RealmsHold implements FabricClientGameTest {
	private static final AtomicBoolean ON = new AtomicBoolean();
	private static final Identifier CLOSED = Identifier.fromNamespaceAndPath("pandorical-gametest", "closed");
	private static final Identifier FLEETING = Identifier.fromNamespaceAndPath("pandorical-gametest", "fleeting");
	private static final Component KEEPER_SAYS = Component.literal("The test keeper holds them: its door is the way out");

	// Who holds the player now, and what happened to them, in order.
	private static final AtomicBoolean outerHolds = new AtomicBoolean();
	private static final AtomicBoolean innerHolds = new AtomicBoolean();
	private static final AtomicBoolean hostHolds = new AtomicBoolean();
	private static final AtomicBoolean stubbornHolds = new AtomicBoolean();
	private static final AtomicBoolean guardHolds = new AtomicBoolean();
	private static final List<String> calls = new CopyOnWriteArrayList<>();
	private static final AtomicReference<VisitApi.Reason> outerTold = new AtomicReference<>();

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, "pandorical", session -> {
			AtomicReference<String> complaint = new AtomicReference<>();
			List<String> crossings = new CopyOnWriteArrayList<>();
			session.onServer(server -> {
				register(crossings);
				ON.set(true);
				try {
					realms(server);
					leaving(session.player());
					guard(server, session.player());
					// Into the closed world through its door, then out again the same way, which is when
					// it is left; the listener must not hear of it until the move is over.
					ServerPlayer player = session.player();
					ServerLevel nether = server.getLevel(Level.NETHER);
					PandoricalApi.visits().throughDoor(() -> player.teleport(transition(nether, 0.5, 130, 0.5)));
					check(player.level().dimension() == Level.NETHER, "a keeper's own door crosses the edge");
					check(PandoricalApi.visits().teleportRefusal(player, server.overworld(), Vec3.ZERO) != null,
						"and back out of it is refused to anything but a door");
					crossings.clear();
					PandoricalApi.visits().throughDoor(() -> player.teleport(transition(server.overworld(), 0.5, 100, 0.5)));
					check(player.level().dimension() == Level.OVERWORLD, "out through the door");
					check(crossings.isEmpty(), "nobody is told of a realm left while the teleport out of it is still running: " + crossings);
				} catch (AssertionError e) {
					complaint.set(e.getMessage());
				}
			});
			check(complaint.get() == null, complaint.get());

			session.waitTicks(5);
			session.onServer(server -> {
				ON.set(false);
				outerHolds.set(false);
				innerHolds.set(false);
				hostHolds.set(false);
				stubbornHolds.set(false);
				guardHolds.set(false);
			});
			check(crossings.contains("left " + CLOSED + " from minecraft:the_nether to minecraft:overworld"),
				"leaving the realm is told once the move is over: " + crossings);
			check(crossings.stream().filter(line -> line.startsWith("left ")).count() == 1, "told once: " + crossings);
			check(crossings.contains("entered " + CLOSED), "and coming into it is told too: " + crossings);
		});
	}

	private static void register(List<String> crossings) {
		RealmApi realms = PandoricalApi.realms();
		realms.register(new RealmApi.Realm(CLOSED, Component.literal("The test's closed world"),
			dimension -> ON.get() && dimension == Level.NETHER, EnumSet.of(RealmApi.Trait.DOORS_ONLY, RealmApi.Trait.HOLDS_PACK)));
		// One that throws is skipped, never the reason the next is not found.
		realms.register(new RealmApi.Realm(Identifier.fromNamespaceAndPath("pandorical-gametest", "broken"), Component.literal("Broken"),
			dimension -> {
				if (ON.get() && dimension == Level.END) throw new IllegalStateException("a realm that cannot say");
				return false;
			}, Set.of()));
		realms.register(new RealmApi.Realm(FLEETING, Component.literal("The test's fleeting world"),
			dimension -> ON.get() && dimension == Level.END, EnumSet.of(RealmApi.Trait.EPHEMERAL, RealmApi.Trait.SEALED)));

		VisitApi visits = PandoricalApi.visits();
		visits.register(keeper("outer", outerHolds, true, true));
		visits.register(keeper("inner", innerHolds, false, true));
		visits.register(keeper("stubborn", stubbornHolds, false, false));
		visits.register(new VisitApi.Keeper() {
			public Identifier id() { return Identifier.fromNamespaceAndPath("pandorical-gametest", "guard"); }
			public boolean holds(ServerPlayer player) { return ON.get() && guardHolds.get(); }
			public boolean leave(ServerPlayer player, VisitApi.Reason why) { return false; }
			public Component refuseTeleport(ServerPlayer player, ServerLevel to, Vec3 at) {
				return ON.get() && guardHolds.get() ? KEEPER_SAYS : null;
			}
		});
		PandoricalApi.sideTrips().host(new SideTripApi.Host() {
			public boolean holds(ServerPlayer player) { return ON.get() && hostHolds.get(); }
			public void sendBack(ServerPlayer player) {
				calls.add("host");
				hostHolds.set(false);
			}
		});
		visits.onLeftRealm((player, realm, from, to) -> {
			if (ON.get()) crossings.add("left " + realm.id() + " from " + from.identifier() + " to " + to.identifier());
		});
		visits.onEnteredRealm((player, realm, from, to) -> {
			if (ON.get()) crossings.add("entered " + realm.id());
		});
	}

	private static VisitApi.Keeper keeper(String name, AtomicBoolean held, boolean outer, boolean lets) {
		return new VisitApi.Keeper() {
			public Identifier id() { return Identifier.fromNamespaceAndPath("pandorical-gametest", name); }
			public boolean holds(ServerPlayer player) { return ON.get() && held.get(); }
			public boolean leave(ServerPlayer player, VisitApi.Reason why) {
				calls.add(name);
				if (outer) outerTold.set(why);
				if (!lets) return false;
				held.set(false);
				return true;
			}
			public boolean letsStepAside(ServerPlayer player) { return outer; }
		};
	}

	private static void realms(MinecraftServer server) {
		RealmApi realms = PandoricalApi.realms();
		RealmApi.Realm closed = realms.of(Level.NETHER);
		check(closed != null && closed.id().equals(CLOSED), "the nether is the closed realm while the test runs: " + closed);
		check(realms.of(Level.OVERWORLD) == null, "the overworld is no realm at all");
		RealmApi.Realm fleeting = realms.of(Level.END);
		check(fleeting != null && fleeting.id().equals(FLEETING), "a realm that throws is skipped, and the next found: " + fleeting);
		check(realms.has(server.getLevel(Level.NETHER), RealmApi.Trait.DOORS_ONLY)
			&& realms.has(Level.NETHER, RealmApi.Trait.HOLDS_PACK), "the closed realm has its traits");
		check(!realms.has(Level.NETHER, RealmApi.Trait.EPHEMERAL), "and not another's");
		check(realms.has(Level.END, RealmApi.Trait.SEALED) && realms.has(Level.END, RealmApi.Trait.EPHEMERAL)
			&& !realms.has(Level.END, RealmApi.Trait.DOORS_ONLY), "the fleeting one has its own");
		check(!realms.has(server.overworld(), RealmApi.Trait.HOLDS_PACK), "an ordinary world has none");
		boolean refused = false;
		try {
			realms.register(new RealmApi.Realm(CLOSED, Component.literal("Again"), dimension -> false, Set.of()));
		} catch (IllegalArgumentException expected) {
			refused = true;
		}
		check(refused, "a second realm under one id is refused");
		check(realms.all().stream().anyMatch(realm -> realm.id().equals(FLEETING)), "every realm is listed");
	}

	private static void leaving(ServerPlayer player) {
		VisitApi visits = PandoricalApi.visits();
		check(visits.leave(player, VisitApi.Reason.OUTRANKED) == VisitApi.Result.NOT_HELD, "nobody holding them: not held");
		check(visits.heldBy(player) == null, "and held by nobody");

		// An arena demo, a workshop stepped into from it, and a side trip host on top.
		outerHolds.set(true);
		innerHolds.set(true);
		hostHolds.set(true);
		calls.clear();
		VisitApi.Keeper held = visits.heldBy(player);
		check(held != null && held.id().getPath().equals("inner"), "held by the innermost visit: " + (held == null ? null : held.id()));
		check(PandoricalApi.sideTrips().mayStepAside(player), "a keeper letting them step aside is a side trip permit");
		VisitApi.Result result = visits.leave(player, VisitApi.Reason.OUTRANKED);
		check(result == VisitApi.Result.LEFT, "out of every visit: " + result);
		check(calls.equals(List.of("host", "inner", "outer")), "side trips called back first, the outer visit last: " + calls);
		check(outerTold.get() == VisitApi.Reason.OUTRANKED, "the keeper is told why");

		// An inner visit that will not let go: the outer one is not asked to hand anything back.
		outerHolds.set(true);
		stubbornHolds.set(true);
		calls.clear();
		result = visits.leave(player, VisitApi.Reason.PLAYER);
		check(result == VisitApi.Result.REFUSED, "a keeper refusing: refused, " + result);
		check(calls.equals(List.of("stubborn")) && outerHolds.get(), "and the outer visit untouched under it: " + calls);
		stubbornHolds.set(false);

		// Dead: nothing handed to a body survives the respawn.
		calls.clear();
		float health = player.getHealth();
		player.setHealth(0);
		try {
			result = visits.leave(player, VisitApi.Reason.WORLD_ENDED);
		} finally {
			player.setHealth(health);
		}
		check(result == VisitApi.Result.DEAD && calls.isEmpty(), "a dead player is not taken out: " + result + " " + calls);
		outerHolds.set(false);
	}

	private static void guard(MinecraftServer server, ServerPlayer player) {
		ServerLevel nether = server.getLevel(Level.NETHER);
		String name = player.getGameProfile().name();

		guardHolds.set(true);
		List<Component> said = tp(server, nether, "tp " + name + " 0.5 130 0.5");
		check(player.level().dimension() == Level.OVERWORLD, "/tp across a doors-only edge does not move them");
		check(said.stream().anyMatch(line -> line.getString().equals(KEEPER_SAYS.getString())), "and says the keeper's reason: " + text(said));
		check(player.teleport(transition(nether, 0.5, 130, 0.5)) == null && player.level().dimension() == Level.OVERWORLD,
			"another mod's teleport across it fails too");

		guardHolds.set(false);
		said = tp(server, nether, "tp " + name + " 0.5 130 0.5");
		check(player.level().dimension() == Level.OVERWORLD, "with no keeper's reason the edge still holds");
		check(text(said).contains("The test's closed world is entered and left by its own way"), "and names the realm: " + text(said));
		check(PandoricalApi.visits().teleportRefusal(player, server.overworld(), Vec3.ZERO) == null, "a teleport within one world is nobody's business");
		check(PandoricalApi.visits().throughDoor(() -> PandoricalApi.visits().teleportRefusal(player, nether, Vec3.ZERO)) == null,
			"through a door the edge is open");
	}

	private static List<Component> tp(MinecraftServer server, ServerLevel level, String command) {
		List<Component> said = new ArrayList<>();
		CommandSource listener = new CommandSource() {
			public void sendSystemMessage(Component message) { said.add(message); }
			public boolean acceptsSuccess() { return true; }
			public boolean acceptsFailure() { return true; }
			public boolean shouldInformAdmins() { return false; }
		};
		server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSource(listener).withLevel(level), command);
		return said;
	}

	private static String text(List<Component> said) {
		return String.join(" | ", said.stream().map(Component::getString).toList());
	}

	private static TeleportTransition transition(ServerLevel level, double x, double y, double z) {
		return new TeleportTransition(level, new Vec3(x, y, z), Vec3.ZERO, 0, 0, Set.of(), TeleportTransition.DO_NOTHING);
	}

	private static void check(boolean ok, String complaint) {
		if (!ok) throw new AssertionError(complaint);
	}
}
