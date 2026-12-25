package justfatlard.pandorical.gametest;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.ServerSocket;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.Supplier;

import justfatlard.pandorical.api.DialogApi;
import justfatlard.pandorical.api.PandoricalApi;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

/**
 * A player whose connection drops with a dialog open, or a screen written as data, has walked away from
 * it, and whoever opened it is told so once, on the server's own thread, with the player still in the
 * world to be acted on.
 */
public final class LeavesMidDialog implements FabricClientGameTest {
	private static final Identifier SCREEN = Identifier.fromNamespaceAndPath("pandorical_test", "leaving");

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestDedicatedServerContext server = context.worldBuilder().createServer(onFreePort())) {
			drops(context, server, "a dialog", (player, told) -> {
				PandoricalApi.dialogs().open(player, new DialogApi.Dialog("Tess", "Well?", List.of(DialogApi.Choice.of("OK"))),
					(who, index) -> told.accept(who, index == DialogApi.WALKED_AWAY ? "left" : "answer " + index));
				return PandoricalApi.dialogs().isOpen(player);
			});
			drops(context, server, "a data screen", (player, told) -> PandoricalApi.screenFiles().show(player, SCREEN, Map.of(),
				(who, button) -> told.accept(who, button == null ? "left" : "button " + button)));
		}
		System.out.println("[pandorical test] PASSED LeavesMidDialog");
	}

	/** Opens it for a player who then drops, and checks what its opener is told, and when. */
	private static void drops(ClientGameTestContext context, TestDedicatedServerContext server, String what,
			BiPredicate<ServerPlayer, BiConsumer<ServerPlayer, String>> opens) {
		List<String> heard = new CopyOnWriteArrayList<>();
		TestDedicatedServerConnection connection = server.connect();
		connection.waitForChunksRender();
		server.waitFor(s -> PandoricalApi.isContentReady(connection.getServerPlayer()));
		ServerPlayer player = server.computeOnServer(s -> connection.getServerPlayer());
		server.runOnServer(s -> check(opens.test(player, (who, told) -> heard.add(told
				+ (s.isSameThread() ? "" : " off the server's thread")
				+ (s.getPlayerList().getPlayer(who.getUUID()) == who ? "" : " with the player gone")))
			&& heard.isEmpty(), what + " did not open: the scene is wrong"));
		String wrong = dropHeld(context, server, player, () -> heard.isEmpty() ? null : what + "'s opener was told while the server's thread was held: " + heard);
		check(wrong == null, wrong);
		check(heard.equals(List.of("left")), what + "'s opener was told " + heard);
	}

	/**
	 * Cuts the player's connection while the server's own thread is held, and gives what was wrong by the
	 * end of the hold, or null. What the drop does off that thread is done by then; what waits for it is not.
	 */
	private static @Nullable String dropHeld(ClientGameTestContext context, TestDedicatedServerContext server,
			ServerPlayer player, Supplier<@Nullable String> undone) {
		String wrong = server.computeOnServer(s -> {
			Minecraft.getInstance().getConnection().getConnection().disconnect(Component.literal("cut"));
			for (int i = 0; i < 100 && player.connection.isAcceptingMessages(); i++) sleep(50);
			check(!player.connection.isAcceptingMessages(), "the server never saw the connection drop: the scene is wrong");
			sleep(500);
			return undone.get();
		});
		context.waitFor(client -> client.level == null);
		context.waitTicks(20);
		context.setScreen(TitleScreen::new);
		server.runOnServer(s -> check(s.getPlayerList().getPlayers().isEmpty(), "the player is still on"));
		return wrong;
	}

	private static void sleep(long millis) {
		try {
			Thread.sleep(millis);
		} catch (InterruptedException e) {
			throw new AssertionError(e);
		}
	}

	/** Not the default port: a real server may be running beside the test. */
	private static Properties onFreePort() {
		Properties properties = new Properties();
		try (ServerSocket socket = new ServerSocket(0)) {
			properties.setProperty("server-port", String.valueOf(socket.getLocalPort()));
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		return properties;
	}

	private static void check(boolean ok, String complaint) {
		if (!ok) throw new AssertionError(complaint);
	}
}
