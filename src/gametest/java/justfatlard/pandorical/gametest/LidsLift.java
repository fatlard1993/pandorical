package justfatlard.pandorical.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.ScreenBuilder;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.core.Direction;
import net.minecraft.world.Container;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;

/**
 * A chest, both halves of a double one, a trapped chest, a barrel and a shulker box opened on a screen
 * of ours lift their lids on the player's own screen, hold them up past the game's recount, drop them
 * on closing, and do it all again the second time. A trapped chest powers what is beside it meanwhile.
 */
public final class LidsLift implements FabricClientGameTest {
	private static final int CHEST = 0, LEFT = 1, RIGHT = 2, TRAPPED = 3, BARREL = 4, SHULKER = 5;
	private final List<String> wrong = new ArrayList<>();

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			world.getConnection().waitForChunksRender();
			BlockPos start = world.getServer().computeOnServer(s -> {
				var player = world.getConnection().getServerPlayer();
				BlockPos at = player.blockPosition().offset(-5, 0, 3);
				BlockState chest = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH);
				var level = player.level();
				BlockPos.betweenClosed(at, at.offset(10, 2, 0)).forEach(pos -> level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState()));
				level.setBlock(place(at, CHEST), chest, 18);
				level.setBlock(place(at, LEFT), chest.setValue(ChestBlock.TYPE, ChestType.RIGHT), 18);
				level.setBlock(place(at, RIGHT), chest.setValue(ChestBlock.TYPE, ChestType.LEFT), 18);
				level.setBlock(place(at, TRAPPED), Blocks.TRAPPED_CHEST.defaultBlockState(), 18);
				level.setBlock(place(at, BARREL), Blocks.BARREL.defaultBlockState(), 18);
				level.setBlock(place(at, SHULKER), Blocks.SHULKER_BOX.defaultBlockState(), 18);
				return at;
			});
			context.waitTicks(10);
			for (int time = 1; time <= 2; time++) {
				lid(context, world, start, "chest, time " + time, CHEST);
				lid(context, world, start, "double chest, time " + time, LEFT, RIGHT);
				lid(context, world, start, "trapped chest, time " + time, TRAPPED);
				lid(context, world, start, "barrel, time " + time, BARREL);
				lid(context, world, start, "shulker box, time " + time, SHULKER);
			}
			outOfReach(context, world, start);
			twoAtOnce(context, world, start);
		}
		if (!wrong.isEmpty()) throw new AssertionError(String.join("; ", wrong));
	}

	private void lid(ClientGameTestContext context, TestSingleplayerContext world, BlockPos start, String name, int... blocks) {
		open(world, start, blocks[0]);
		// Long enough to lift, and then for the game to count again several times.
		context.waitTicks(40);
		for (int block : blocks) {
			if (!up(context, place(start, block))) wrong.add("the lid of the " + name + " is not up while it is open");
		}
		if (blocks[0] == TRAPPED && signal(world, start) == 0) wrong.add("the " + name + " gives no power while it is open");
		world.getServer().runOnServer(s -> world.getConnection().getServerPlayer().closeContainer());
		context.waitTicks(25);
		for (int block : blocks) {
			if (!down(context, place(start, block))) wrong.add("the lid of the " + name + " is not down after it was closed");
		}
		if (blocks[0] == TRAPPED && signal(world, start) != 0) wrong.add("the " + name + " still gives power once closed");
	}

	/** Carried off with the chest still open on the screen: it shuts behind them, and opens again the next time. */
	private void outOfReach(ClientGameTestContext context, TestSingleplayerContext world, BlockPos start) {
		open(world, start, CHEST);
		context.waitTicks(20);
		world.getServer().runOnServer(s -> {
			var player = world.getConnection().getServerPlayer();
			player.teleportTo(player.level(), player.getX(), player.getY(), player.getZ() - 30, Set.of(), 0F, 0F, false);
		});
		context.waitTicks(25);
		if (!down(context, place(start, CHEST))) wrong.add("the chest stayed open with nobody in reach");
		world.getServer().runOnServer(s -> {
			var player = world.getConnection().getServerPlayer();
			player.closeContainer();
			player.teleportTo(player.level(), player.getX(), player.getY(), player.getZ() + 30, Set.of(), 0F, 0F, false);
		});
		context.waitTicks(10);
		lid(context, world, start, "chest walked away from", CHEST);
	}

	/** Somebody looking in on the game's own screen beside one on ours: each is counted once, and counted out alone. */
	private void twoAtOnce(ClientGameTestContext context, TestSingleplayerContext world, BlockPos start) {
		ServerPlayer other = world.getServer().computeOnServer(s -> {
			GameProfile profile = new GameProfile(UUID.randomUUID(), "Other");
			ServerPlayer joined = new ServerPlayer(s, s.overworld(), profile, ClientInformation.createDefault());
			Connection connection = new Connection(PacketFlow.SERVERBOUND);
			new EmbeddedChannel(connection);
			s.getPlayerList().placeNewPlayer(connection, joined, CommonListenerCookie.createInitial(profile, false));
			BlockPos at = place(start, TRAPPED);
			joined.teleportTo(s.overworld(), at.getX() + 0.5, at.getY(), at.getZ() - 1.5, Set.of(), 0F, 0F, false);
			joined.openMenu(s.overworld().getBlockState(at).getMenuProvider(s.overworld(), at));
			return joined;
		});
		open(world, start, TRAPPED);
		context.waitTicks(40);
		int both = signal(world, start);
		if (both != 2) wrong.add("a trapped chest two look into gives " + both + ", not 2");
		// At once: a wrong count is put right by the game's own within a few ticks.
		int atOnce = world.getServer().computeOnServer(s -> {
			world.getConnection().getServerPlayer().closeContainer();
			return s.overworld().getSignal(place(start, TRAPPED), Direction.UP);
		});
		if (atOnce != 1) wrong.add("a trapped chest one still looks into gives " + atOnce + " as the other leaves, not 1");
		context.waitTicks(25);
		int one = signal(world, start);
		if (one != 1) wrong.add("a trapped chest one still looks into gives " + one + ", not 1");
		if (!up(context, place(start, TRAPPED))) wrong.add("the lid fell on somebody still looking in");
		world.getServer().runOnServer(s -> {
			other.closeContainer();
			other.connection.onDisconnect(new DisconnectionDetails(Component.literal("the test is over")));
		});
		context.waitTicks(25);
		int none = signal(world, start);
		if (none != 0) wrong.add("a trapped chest nobody looks into gives " + none);
	}

	private static void open(TestSingleplayerContext world, BlockPos start, int block) {
		world.getServer().runOnServer(s -> {
			var player = world.getConnection().getServerPlayer();
			var level = player.level();
			BlockPos at = place(start, block);
			BlockState state = level.getBlockState(at);
			Container container = state.getBlock() instanceof ChestBlock chest
				? ChestBlock.getContainer(chest, state, level, at, false) : (Container) level.getBlockEntity(at);
			PandoricalApi.screens().openContainer(player, new ScreenBuilder("pandorical-test:lids").size(176, 60)
				.container(container.getContainerSize(), true).build(), container, Set.of());
		});
	}

	private static int signal(TestSingleplayerContext world, BlockPos start) {
		return world.getServer().computeOnServer(s -> s.overworld().getSignal(place(start, TRAPPED), Direction.UP));
	}

	private static boolean up(ClientGameTestContext context, BlockPos pos) {
		return lift(context, pos) > 0.95F;
	}

	private static boolean down(ClientGameTestContext context, BlockPos pos) {
		return lift(context, pos) < 0.05F;
	}

	/** How far up the lid is on the player's own screen, 0 to 1. */
	private static float lift(ClientGameTestContext context, BlockPos pos) {
		return context.computeOnClient(mc -> {
			if (mc.level.getBlockEntity(pos) instanceof ChestBlockEntity chest) return chest.getOpenNess(1F);
			if (mc.level.getBlockEntity(pos) instanceof ShulkerBoxBlockEntity box) return box.getProgress(1F);
			BlockState state = mc.level.getBlockState(pos);
			if (!state.is(Blocks.BARREL)) throw new AssertionError("nothing with a lid at " + pos + ": " + state);
			return state.getValue(BarrelBlock.OPEN) ? 1F : 0F;
		});
	}

	private static BlockPos place(BlockPos start, int block) {
		// The two halves of the double chest stand together, everything else apart.
		return start.offset(block == CHEST ? 10 : block == RIGHT ? 7 : block == LEFT ? 8 : (SHULKER - block) * 2, 0, 0);
	}
}
