package justfatlard.pandorical.gametest;

import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.RealmApi;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;

import java.util.EnumSet;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * A player held at the gate, or standing in a sealed world, is closed off; one who is neither is not.
 *
 * <p>Mail, trades, teleport requests and rides all ask this one question, so a wrong answer here is
 * the same hole in every one of them at once: a letter or a trade reaching somebody still saying
 * the password. Held has to count on its own, because a gate's pen can sit at the world spawn,
 * which is no realm at all.
 *
 * <p>The overworld stands in for a sealed world only while {@link #SEALED} says so, and the gate holds
 * only while {@link #HELD} does: neither registration can be taken back, and every test after this
 * one plays in the overworld.
 */
public final class ClosedOff implements FabricClientGameTest {
	private static final AtomicBoolean SEALED = new AtomicBoolean();
	private static final AtomicBoolean HELD = new AtomicBoolean();
	private static final AtomicBoolean registered = new AtomicBoolean();

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, "pandorical", session -> {
			AtomicReference<String> complaint = new AtomicReference<>();
			session.onServer(server -> {
				register();
				try {
					check(!PandoricalApi.isClosed(session.player()), "a player neither held nor in a sealed world is closed off");
					check(!PandoricalApi.isClosed(null), "nobody at all is closed off");

					HELD.set(true);
					check(PandoricalApi.isClosed(session.player()), "a player held at the gate, outside any realm, is not closed off");
					HELD.set(false);

					SEALED.set(true);
					check(PandoricalApi.isClosed(session.player()), "a player standing in a sealed world is not closed off");
					check(!PandoricalApi.isHeld(session.player()), "a sealed world is not the gate: isHeld stays its own question");
					SEALED.set(false);

					check(!PandoricalApi.isClosed(session.player()), "a player let out of both is still closed off");
				} catch (AssertionError e) {
					complaint.set(e.getMessage());
				} finally {
					HELD.set(false);
					SEALED.set(false);
				}
			});
			check(complaint.get() == null, complaint.get());
		});
	}

	private static void register() {
		if (!registered.compareAndSet(false, true)) return;
		PandoricalApi.heldWhile(player -> HELD.get());
		PandoricalApi.realms().register(new RealmApi.Realm(Identifier.fromNamespaceAndPath("pandorical-gametest", "sealed"),
			Component.literal("The test's sealed world"), dimension -> SEALED.get() && dimension == Level.OVERWORLD,
			EnumSet.of(RealmApi.Trait.SEALED)));
	}

	private static void check(boolean ok, String complaint) {
		if (!ok) throw new AssertionError(complaint);
	}
}
