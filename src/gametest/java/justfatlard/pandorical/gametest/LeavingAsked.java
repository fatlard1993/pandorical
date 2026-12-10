package justfatlard.pandorical.gametest;

import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.RealmApi;
import justfatlard.pandorical.api.VisitApi;
import justfatlard.pandorical.realm.LeaveOffers;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.dialog.DialogScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.commands.CommandSource;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.ClientboundClearDialogPacket;
import net.minecraft.network.protocol.common.ServerboundCustomClickActionPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.dialog.ConfirmationDialog;
import net.minecraft.server.dialog.body.PlainMessage;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/**
 * A teleport out of a doors-only realm asks a held player whether to leave it, on the vanilla dialog,
 * and only their answer to that offer, in time and in place, takes them out by the keeper's own way
 * and on to where the teleport was going.
 *
 * <p>The nether is the closed world, and only while this test runs (see {@link RealmsHold}).
 */
public final class LeavingAsked implements FabricClientGameTest {
	private static final AtomicBoolean ON = new AtomicBoolean();
	private static final AtomicBoolean held = new AtomicBoolean();
	private static final AtomicBoolean stubborn = new AtomicBoolean();
	private static final List<VisitApi.Reason> left = new CopyOnWriteArrayList<>();
	private static final String REALM = "The keep";
	/** Where the keeper's own way out sets them down; the teleport goes on from there. */
	private static final Vec3 HOME = new Vec3(8.5, 120, 8.5);
	private static final AtomicBoolean registered = new AtomicBoolean();

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, "pandorical", session -> {
			step(session, server -> {
				register();
				ON.set(true);
			});
			try {
				asksInsteadOfFailing(session);
				stays(session);
				forgeries(session);
				stubbornKeeper(session);
				someoneElse(session);
				aModsTeleport(session);
			} finally {
				step(session, server -> {
					ON.set(false);
					held.set(false);
					stubborn.set(false);
					session.player().connection.send(ClientboundClearDialogPacket.INSTANCE);
				});
			}
		});
	}

	private static void register() {
		if (!registered.compareAndSet(false, true)) return;
		PandoricalApi.realms().register(new RealmApi.Realm(Identifier.fromNamespaceAndPath("pandorical-gametest", "keep"),
			Component.literal(REALM), dimension -> ON.get() && dimension == Level.NETHER,
			EnumSet.of(RealmApi.Trait.DOORS_ONLY, RealmApi.Trait.HOLDS_PACK)));
		PandoricalApi.visits().register(new VisitApi.Keeper() {
			public Identifier id() { return Identifier.fromNamespaceAndPath("pandorical-gametest", "keep"); }
			public boolean holds(ServerPlayer player) { return ON.get() && held.get(); }
			public boolean leave(ServerPlayer player, VisitApi.Reason why) {
				if (stubborn.get()) return false;
				left.add(why);
				ServerLevel overworld = player.level().getServer().overworld();
				PandoricalApi.visits().throughDoor(() -> player.teleport(transition(overworld, HOME)));
				held.set(false);
				return true;
			}
			public boolean mayLeave(ServerPlayer player, VisitApi.Reason why) { return !stubborn.get(); }
		});
	}

	/** In through the keeper's door, held. */
	private static void goIn(Smoke.Session session) {
		step(session, server -> {
			ServerPlayer player = session.player();
			PandoricalApi.visits().throughDoor(() -> player.teleport(transition(server.getLevel(Level.NETHER), new Vec3(0.5, 130, 0.5))));
			held.set(true);
			left.clear();
			check(player.level().dimension() == Level.NETHER, "into the keep through its door");
		});
	}

	private static void asksInsteadOfFailing(Smoke.Session session) {
		goIn(session);
		step(session, server -> {
			ServerPlayer player = session.player();
			List<Component> said = ownTp(server, player);
			check(player.level().dimension() == Level.NETHER, "a /tp out of the keep went through without asking");
			check(LeaveOffers.pending(player) != null, "a /tp out of the keep was refused instead of offering the way out: " + text(said));
			check(said.isEmpty(), "their own /tp neither fails nor says it teleported them: " + text(said));
		});
		String body = dialogBody(session);
		check(body.equals("Leave " + REALM + " to go to the Overworld at 0, 100, 0? Your things come back as they do when you leave by its own way."),
			"the offer reads: " + body);

		press(session, "Leave and go");
		step(session, server -> {
			ServerPlayer player = session.player();
			check(left.equals(List.of(VisitApi.Reason.PLAYER)), "leaving was the keeper's own way out, for the player: " + left);
			check(player.level().dimension() == Level.OVERWORLD && Math.abs(player.getX() - 0.5) < 0.01 && Math.abs(player.getZ() - 0.5) < 0.01,
				"and then on to where the /tp was going, not left at home: " + player.level().dimension().identifier() + " " + player.position());
			check(LeaveOffers.pending(player) == null, "the offer is spent");
		});
	}

	private static void stays(Smoke.Session session) {
		goIn(session);
		step(session, server -> ownTp(server, session.player()));
		dialogBody(session);
		press(session, "Stay");
		step(session, server -> {
			ServerPlayer player = session.player();
			check(player.level().dimension() == Level.NETHER && held.get() && left.isEmpty(), "staying stays: " + left);
			check(LeaveOffers.pending(player) == null, "and the offer is gone with the answer");
		});
	}

	private static void forgeries(Smoke.Session session) {
		goIn(session);
		step(session, server -> {
			ServerPlayer player = session.player();
			String tp = "execute in minecraft:overworld run tp " + name(player) + " 0.5 100 0.5";
			command(server, tp);
			Identifier first = LeaveOffers.pending(player);
			check(first != null, "offered");

			click(player, Identifier.fromNamespaceAndPath("pandorical", "leave/1234abcd"), "leave");
			check(player.level().dimension() == Level.NETHER && left.isEmpty(), "a made-up offer took them out");
			check(first.equals(LeaveOffers.pending(player)), "and cost the real one");

			click(player, first, "op_me");
			check(player.level().dimension() == Level.NETHER && left.isEmpty(), "an answer that is no button took them out");

			command(server, "execute in minecraft:overworld run tp " + name(player) + " 0.5 101 0.5");
			Identifier second = LeaveOffers.pending(player);
			check(second != null && !second.equals(first), "a new offer replaces the last");
			click(player, first, "leave");
			check(player.level().dimension() == Level.NETHER && left.isEmpty(), "an answer to a replaced offer took them out");

			LongSupplier clock = LeaveOffers.clock;
			long now = clock.getAsLong();
			LeaveOffers.clock = () -> now + 61_000;
			try {
				click(player, second, "leave");
			} finally {
				LeaveOffers.clock = clock;
			}
			check(player.level().dimension() == Level.NETHER && left.isEmpty(), "an offer over a minute old took them out");

			command(server, tp);
			Identifier third = LeaveOffers.pending(player);
			check(third != null, "offered again");
			ServerLevel nether = server.getLevel(Level.NETHER);
			PandoricalApi.visits().throughDoor(() -> player.teleport(transition(server.overworld(), new Vec3(0.5, 120, 0.5))));
			PandoricalApi.visits().throughDoor(() -> player.teleport(transition(nether, new Vec3(0.5, 130, 0.5))));
			check(LeaveOffers.pending(player) == null, "an offer outlived a change of world");
			click(player, third, "leave");
			check(player.level().dimension() == Level.NETHER && left.isEmpty(), "an offer made in another world took them out");
		});
	}

	private static void stubbornKeeper(Smoke.Session session) {
		goIn(session);
		step(session, server -> {
			ServerPlayer player = session.player();
			stubborn.set(true);
			try {
				List<Component> said = command(server, "execute in minecraft:overworld run tp " + name(player) + " 0.5 100 0.5");
				check(LeaveOffers.pending(player) == null, "a keeper that will not let go was offered as a choice");
				check(text(said).contains(REALM + " is entered and left by its own way"), "and the /tp is refused as before: " + text(said));
				check(player.teleport(transition(server.overworld(), new Vec3(0.5, 100, 0.5))) == null && LeaveOffers.pending(player) == null,
					"a mod's teleport is refused with no offer too");
				check(!PandoricalApi.visits().offerLeave(player, Component.literal("anywhere"), p -> {}), "and a mod asking is told no");
			} finally {
				stubborn.set(false);
			}
			check(player.level().dimension() == Level.NETHER, "still in");
		});
	}

	private static void someoneElse(Smoke.Session session) {
		goIn(session);
		step(session, server -> {
			ServerPlayer player = session.player();
			ArmorStand op = new ArmorStand(server.overworld(), 0, 100, 0);
			op.setCustomName(Component.literal("Opal"));
			List<Component> said = new ArrayList<>();
			server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSource(listener(said))
				.withEntity(op).withLevel(server.overworld()), "tp " + name(player) + " 0.5 100 0.5");
			check(LeaveOffers.pending(player) != null, "the player moved by someone else is asked");
			check(text(said).equals("Asked " + name(player) + " to leave " + REALM + " first"),
				"and whoever moved them is told so, not given an error: " + text(said));
		});
		String body = dialogBody(session);
		check(body.equals("Opal wants to bring you to the Overworld at 0, 100, 0. Leave " + REALM
			+ " to go? Your things come back as they do when you leave by its own way."), "the offer reads: " + body);
		press(session, "Leave and go");
		step(session, server -> check(session.player().level().dimension() == Level.OVERWORLD
			&& Math.abs(session.player().getX() - 0.5) < 0.01, "taken where they were sent once they said yes"));
	}

	private static void aModsTeleport(Smoke.Session session) {
		goIn(session);
		step(session, server -> {
			ServerPlayer player = session.player();
			check(player.teleport(transition(server.overworld(), new Vec3(4.5, 100, 4.5))) == null, "a mod's teleport out does not go through");
			check(LeaveOffers.pending(player) != null, "and the player is asked instead");
		});
		press(session, "Leave and go");
		step(session, server -> check(session.player().level().dimension() == Level.OVERWORLD
			&& Math.abs(session.player().getX() - 4.5) < 0.01, "the mod's teleport made once they are out: " + session.player().position()));
	}

	/** The text of the dialog the client is showing: what the player reads. */
	private static String dialogBody(Smoke.Session session) {
		session.waitTicks(5);
		return session.context().computeOnClient(client -> {
			Screen screen = client.gui.screen();
			if (!(screen instanceof DialogScreen<?> dialogScreen)) throw new AssertionError("no dialog on the client, but " + screen);
			check(screen.getTitle().getString().equals(REALM), "the dialog is titled for the realm: " + screen.getTitle().getString());
			try {
				Field field = DialogScreen.class.getDeclaredField("dialog");
				field.setAccessible(true);
				if (!(field.get(dialogScreen) instanceof ConfirmationDialog dialog)) throw new AssertionError("not a confirmation");
				return ((PlainMessage) dialog.common().body().getFirst()).contents().getString();
			} catch (ReflectiveOperationException e) {
				throw new AssertionError(e);
			}
		});
	}

	/** Presses the dialog's button as the player would, and lets the answer reach the server. */
	private static void press(Smoke.Session session, String label) {
		session.waitTicks(5);
		session.context().runOnClient(client -> {
			Screen screen = client.gui.screen();
			if (!(screen instanceof DialogScreen<?>)) throw new AssertionError("no dialog to answer, but " + screen);
			for (GuiEventListener child : screen.children()) {
				if (child instanceof AbstractButton button && button.getMessage().getString().equals(label)) {
					button.onPress(new KeyEvent(257, 0, 0, false));
					return;
				}
			}
			throw new AssertionError("no " + label + " button on the dialog");
		});
		session.waitTicks(5);
	}

	private static void click(ServerPlayer player, Identifier id, String choice) {
		CompoundTag tag = new CompoundTag();
		tag.putString("choice", choice);
		player.connection.handleCustomClickAction(new ServerboundCustomClickActionPacket(id, Optional.of(tag)));
	}

	private static List<Component> command(MinecraftServer server, String command) {
		List<Component> said = new ArrayList<>();
		server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSource(listener(said)), command);
		return said;
	}

	/** The player's own {@code /tp @s 0.5 100 0.5}, typed in the keep, to the overworld. */
	private static List<Component> ownTp(MinecraftServer server, ServerPlayer player) {
		List<Component> said = new ArrayList<>();
		server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSource(listener(said))
			.withEntity(player).withLevel(server.overworld()), "tp @s 0.5 100 0.5");
		return said;
	}

	private static CommandSource listener(List<Component> said) {
		return new CommandSource() {
			public void sendSystemMessage(Component message) { said.add(message); }
			public boolean acceptsSuccess() { return true; }
			public boolean acceptsFailure() { return true; }
			public boolean shouldInformAdmins() { return false; }
		};
	}

	private static String name(ServerPlayer player) {
		return player.getGameProfile().name();
	}

	private static String text(List<Component> said) {
		return String.join(" | ", said.stream().map(Component::getString).toList());
	}

	private static TeleportTransition transition(ServerLevel level, Vec3 at) {
		return new TeleportTransition(level, at, Vec3.ZERO, 0, 0, Set.of(), TeleportTransition.DO_NOTHING);
	}

	private static void step(Smoke.Session session, Consumer<MinecraftServer> what) {
		AtomicReference<AssertionError> failed = new AtomicReference<>();
		session.onServer(server -> {
			try {
				what.accept(server);
			} catch (AssertionError e) {
				failed.set(e);
			}
		});
		if (failed.get() != null) throw failed.get();
	}

	private static void check(boolean ok, String complaint) {
		if (!ok) throw new AssertionError(complaint);
	}
}
