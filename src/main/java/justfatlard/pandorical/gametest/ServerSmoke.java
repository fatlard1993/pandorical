package justfatlard.pandorical.gametest;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.GameType;

import java.util.UUID;

/**
 * {@link Smoke}'s half for a server gametest: the mod is loaded, the run's level, and a player.
 *
 * <p>Nothing here touches a client class, so a headless server can load it. {@link Smoke} cannot be
 * used there: it is written against the client test API from its first line.
 *
 * <p>A server test has no world of its own to bring up: one server runs every test of every loaded
 * test mod, in one world, so the cost a smoke run saves on a client (a world per test) is not there.
 * A test gates itself on {@link #full()} only when its own body is slow: a long wait, a big build.
 */
public final class ServerSmoke {
	private ServerSmoke() {}

	/**
	 * Whether this is the thorough run, {@code -Ptest.level=full}: the same switch as
	 * {@link Smoke#full()}, which reads it from here.
	 */
	public static boolean full() {
		return "full".equalsIgnoreCase(System.getProperty("pandorical.test.level", "smoke"));
	}

	/**
	 * Fails unless the mod under test is loaded: a test source set that has quietly stopped
	 * including its own mod would otherwise pass by testing nothing at all.
	 */
	public static void loaded(GameTestHelper helper, String modId) {
		helper.assertTrue(FabricLoader.getInstance().isModLoaded(modId),
			Component.literal(modId + " is not loaded: the test is testing nothing"));
	}

	/**
	 * The whole of a smoke test: the mod loaded, its entrypoints run without throwing (or the server
	 * would not have started), its mixins bound (or it would not have loaded), and its data read (or
	 * the world would not have come up).
	 */
	public static void run(GameTestHelper helper, String modId) {
		loaded(helper, modId);
		helper.succeed();
	}

	/**
	 * A player joined to the server as a connection would be, in the given game mode, standing at the
	 * test's own origin. Leave it with {@link #leave} at the end of the test.
	 *
	 * <p>Where {@link GameTestHelper#makeMockServerPlayerInLevel()} falls short. Its player is always
	 * in creative, whatever its game mode is set to, so mobs ignore it and it takes no damage; and no
	 * test player's own tick ever runs, because the server ticks a player through its network
	 * connection and a test player's is not one the server knows of. This one is in the mode asked
	 * for, and its tick is run once a server tick for as long as the test runs: it burns, drowns,
	 * falls out of the world, gets hungry and finishes eating.
	 *
	 * <p>What it still is not: a client. It never moves of its own accord (a real player's movement
	 * is the client's to send), never answers Pandorical's handshake, so
	 * {@code PandoricalApi.isAvailable(player)} is false and anything only a Pandorical client is
	 * offered never reaches it, and everything sent to it goes nowhere.
	 *
	 * @param name distinct per test, since a name is how much of the game (and many mods) tells
	 *             players apart, and every test in a run shares one server
	 */
	public static ServerPlayer player(GameTestHelper helper, String name, GameType mode) {
		MinecraftServer server = helper.getLevel().getServer();
		GameProfile profile = new GameProfile(UUID.randomUUID(), name);
		ServerPlayer player = new ServerPlayer(server, helper.getLevel(), profile, ClientInformation.createDefault());
		Connection connection = new Connection(PacketFlow.SERVERBOUND);
		new EmbeddedChannel(connection);
		server.getPlayerList().placeNewPlayer(connection, player, CommonListenerCookie.createInitial(profile, false));
		player.setGameMode(mode);
		var origin = helper.absolutePos(net.minecraft.core.BlockPos.ZERO.above());
		player.teleportTo(helper.getLevel(), origin.getX() + 0.5, origin.getY(), origin.getZ() + 0.5,
			java.util.Set.of(), 0, 0, true);
		helper.onEachTick(() -> {
			if (!player.isRemoved()) player.doTick();
		});
		return player;
	}

	/**
	 * The player logs out, as a closed connection does: off the player list and out of the world,
	 * and every mod's disconnect handler told. A player left behind stays on the server for every
	 * test after.
	 */
	public static void leave(ServerPlayer player) {
		if (player.level().getServer().getPlayerList().getPlayer(player.getUUID()) == null) return;
		player.connection.onDisconnect(new DisconnectionDetails(Component.literal("the test is over")));
	}
}
