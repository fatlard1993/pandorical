package justfatlard.pandorical.gametest;

import justfatlard.pandorical.sleep.SleepSpeed;
import justfatlard.pandorical.sleep.SleepWorld;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.clock.WorldClock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * Sleeping with the option on speeds the overworld's clock up to the chosen speed instead of skipping
 * the night, and puts it back once the sleeper wakes at morning; with it off, the night is skipped as
 * vanilla skips it; and a clock left sped up is put back. Lying down is counted at once in the action
 * bar, and a night sped up on a world with a lot to tick does not leave the server behind.
 */
public final class SleepSpeeds implements FabricClientGameTest {
	private static final int FASTEST = 20;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.runCommand("difficulty peaceful");
			// A test world stops the clock for determinism; the night only passes with it running
			server.runCommand("gamerule advance_time true");
			BlockPos bed = server.computeOnServer(s -> connection.getServerPlayer().blockPosition().east(3));
			server.runOnServer(s -> placeBed(s, bed));

			server.runOnServer(s -> {
				SleepSpeed.choose(s, true);
				SleepSpeed.chooseFastest(s, FASTEST);
			});
			server.runCommand("time set midnight");
			// Another player in the world and awake: the sleeper is counted the moment they lie down, one
			// of two, not left out for the seconds before the night may speed up for them
			ServerPlayer ann = server.computeOnServer(s -> join(s, "Ann"));
			sleep(server, connection, bed);
			String told = "";
			// Waited for by what it says: in a client shared with other mods' tests the action bar
			// can still hold another's message, such as a chest's lock, when the sleeper lies down.
			for (int i = 0; i < 80 && !told.contains("asleep"); i++) {
				context.waitTick();
				told = context.computeOnClient(SleepSpeeds::actionBar);
			}
			java.util.List<String> failed = new java.util.ArrayList<>();
			if (!(told.contains("1 of 2 asleep") && !told.contains("needed"))) failed.add("lain down beside a player awake, the sleeper was told \"" + told + "\"");
			server.runOnServer(s -> leave(ann));
			// The speed-up waits for the five seconds vanilla wants in bed; the count above did not
			for (int i = 0; i < 200 && server.computeOnServer(s -> rate(s)) != FASTEST; i++) context.waitTick();
			check(server.computeOnServer(s -> rate(s)) == FASTEST, "with everyone asleep, the clock runs " + FASTEST + " times faster");
			// The same action bar, read the same way, counts down to dawn: the check above read something
			// The bar is sent every ten ticks, so the one read the tick the speed-up began may be the last count's.
			String counting = context.computeOnClient(SleepSpeeds::actionBar);
			for (int i = 0; i < 40 && !counting.contains("dawn in"); i++) {
				context.waitTick();
				counting = context.computeOnClient(SleepSpeeds::actionBar);
			}
			check(counting.contains("dawn in"), "a sped night's action bar does not count down to dawn: \"" + counting + "\"");
			check(server.computeOnServer(s -> connection.getServerPlayer().isSleeping()), "the night was skipped rather than sped up");
			check(awake(context, server, connection, 2400), "the sleeper never woke");
			context.waitTicks(5);
			check(server.computeOnServer(s -> rate(s)) == 1.0F, "once the sleeper woke, the clock runs at its own speed again");

			server.runOnServer(s -> SleepSpeed.choose(s, false));
			server.runCommand("time set midnight");
			sleep(server, connection, bed);
			check(awake(context, server, connection, 400), "with the option off, the sleeper never woke");
			check(server.computeOnServer(s -> rate(s)) == 1.0F, "with the option off, the clock was sped up");

			// Sped up and recorded, then the sleeper gone with no tick between: what a crash mid-night leaves
			server.runOnServer(s -> SleepSpeed.choose(s, true));
			server.runCommand("time set midnight");
			sleep(server, connection, bed);
			context.waitTicks(110);
			server.runOnServer(s -> {
				connection.getServerPlayer().stopSleepInBed(true, true);
				SleepSpeed.restoreLeftOver(s);
			});
			check(server.computeOnServer(s -> rate(s)) == 1.0F, "a clock left sped up was put back at start");

			// More night than a server tick has room for: each extra tick costing 10 ms on a stand-in clock,
			// only what fits the sped night's 20 ms is done, and the rest dropped rather than run over
			int rounds = server.computeOnServer(s -> {
				long[] now = {0};
				SleepWorld.clock = () -> now[0] += 10_000_000L;
				try {
					SleepWorld.startTick();
					return SleepWorld.simulate(s.overworld(), 39);
				} finally {
					SleepWorld.clock = System::nanoTime;
				}
			});
			if (rounds > 3) failed.add("a sped night with 39 extra ticks of 10 ms each to do did " + rounds + " in one server tick");
			if (!failed.isEmpty()) throw new AssertionError(String.join("; ", failed));
		}
	}

	/** A player joined to the server's list as a connection would be, as Pandorical's ServerSmoke does. */
	private static ServerPlayer join(MinecraftServer server, String name) {
		com.mojang.authlib.GameProfile profile = new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), name);
		ServerPlayer player = new ServerPlayer(server, server.overworld(), profile, net.minecraft.server.level.ClientInformation.createDefault());
		net.minecraft.network.Connection link = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
		new io.netty.channel.embedded.EmbeddedChannel(link);
		server.getPlayerList().placeNewPlayer(link, player, net.minecraft.server.network.CommonListenerCookie.createInitial(profile, false));
		return player;
	}

	private static void leave(ServerPlayer player) {
		if (player.level().getServer().getPlayerList().getPlayer(player.getUUID()) == null) return;
		player.connection.onDisconnect(new net.minecraft.network.DisconnectionDetails(net.minecraft.network.chat.Component.literal("the test is over")));
	}

	/** What the action bar says now, or nothing. */
	private static String actionBar(net.minecraft.client.Minecraft client) {
		try {
			java.lang.reflect.Field field = net.minecraft.client.gui.Hud.class.getDeclaredField("overlayMessageString");
			field.setAccessible(true);
			Object message = field.get(client.gui.hud);
			return message == null ? "" : ((net.minecraft.network.chat.Component) message).getString();
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("cannot read the action bar", e);
		}
	}

	private static void placeBed(MinecraftServer server, BlockPos foot) {
		BlockState bed = Blocks.BED.pick(net.minecraft.world.item.DyeColor.RED).defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST);
		server.overworld().setBlockAndUpdate(foot, bed.setValue(BlockStateProperties.BED_PART, BedPart.FOOT));
		server.overworld().setBlockAndUpdate(foot.east(), bed.setValue(BlockStateProperties.BED_PART, BedPart.HEAD));
	}

	private static void sleep(TestServerContext server, TestServerConnection connection, BlockPos foot) {
		server.runOnServer(s -> {
			ServerPlayer player = connection.getServerPlayer();
			check(player.startSleeping(foot.east()), "the player lay down in the bed");
			// Lying down this way skips the count vanilla skips the night by; without it no night is ever skipped
			player.level().updateSleepingPlayerList();
		});
	}

	/** Asked of the server between ticks: {@code waitFor} asks on the client thread, which may not reach the server. */
	private static boolean awake(ClientGameTestContext context, TestServerContext server, TestServerConnection connection, int ticks) {
		for (int i = 0; i < ticks; i++) {
			if (server.computeOnServer(s -> !connection.getServerPlayer().isSleeping())) return true;
			context.waitTick();
		}
		return false;
	}

	private static Holder<WorldClock> clock(MinecraftServer server) {
		return server.overworld().dimensionType().defaultClock().orElseThrow();
	}

	private static float rate(MinecraftServer server) {
		return server.clockManager().getInstance(clock(server)).rate();
	}

	private static void check(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}
}
