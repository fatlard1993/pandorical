package justfatlard.pandorical.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/**
 * The right click that opens a chest or a furnace, still held as the mouse moves over the screen,
 * moves nothing in or out. A press made on the screen still sweeps: left whole stacks, right one each.
 */
public final class OpenedByAHeldClick implements FabricClientGameTest {
	private static final int LEFT = InputConstants.MOUSE_BUTTON_LEFT;
	private static final int RIGHT = InputConstants.MOUSE_BUTTON_RIGHT;
	private final List<String> wrong = new ArrayList<>();

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			world.getConnection().waitForChunksRender();
			for (Block block : List.of(Blocks.CHEST, Blocks.FURNACE)) opened(context, world, block);
		}
		if (!wrong.isEmpty()) throw new AssertionError(String.join("; ", wrong));
	}

	private void opened(ClientGameTestContext context, TestSingleplayerContext world, Block block) {
		String name = block.getName().getString().toLowerCase();
		BlockPos at = world.getServer().computeOnServer(s -> {
			var player = world.getConnection().getServerPlayer();
			BlockPos front = player.blockPosition().offset(0, 1, 2);
			player.level().setBlockAndUpdate(front.above(), Blocks.AIR.defaultBlockState());
			// The last one would spill what it holds, for the player to pick up.
			if (player.level().getBlockEntity(front) instanceof Container last) last.clearContent();
			player.level().setBlockAndUpdate(front, block.defaultBlockState());
			((Container) player.level().getBlockEntity(front)).setItem(0, new ItemStack(Items.OAK_LOG, 8));
			player.getInventory().clearContent();
			// The hand stays empty, and so does the slot after the coal: a sweep begins on bare ground.
			player.getInventory().setItem(9, new ItemStack(Items.COAL, 8));
			player.connection.teleport(player.blockPosition().getX() + 0.5, player.getY(), player.blockPosition().getZ() + 0.5, 0, 0);
			return front;
		});
		context.waitTicks(10);

		context.getInput().holdMouse(RIGHT);
		context.waitFor(mc -> mc.gui.screen() instanceof AbstractContainerScreen<?>);
		context.waitTicks(3);
		int coal = context.computeOnClient(mc -> mc.player.containerMenu.slots.stream().filter(slot -> slot.getItem().is(Items.COAL)).findFirst().orElseThrow().index);
		for (int slot : new int[] {0, coal, coal + 1, coal, 0}) over(context, slot);
		context.getInput().releaseMouse(RIGHT);
		context.waitTicks(5);
		String after = contents(world, at);
		if (!after.equals("8 coal in the pack, 8 logs in the block, 0 held")) wrong.add("a held click opened the " + name + " and moved things: " + after);

		sweep(context, coal, RIGHT);
		after = contents(world, at);
		if (!after.equals("7 coal in the pack, 8 logs in the block, 0 held")) wrong.add("a right drag in the " + name + " did not move one coal: " + after);
		sweep(context, coal, LEFT);
		after = contents(world, at);
		if (!after.equals("0 coal in the pack, 8 logs in the block, 0 held")) wrong.add("a left drag in the " + name + " did not move the coal: " + after);

		world.getServer().runOnServer(s -> world.getConnection().getServerPlayer().closeContainer());
		context.waitFor(mc -> mc.gui.screen() == null);
		context.waitTicks(3);
	}

	private static void sweep(ClientGameTestContext context, int coal, int button) {
		over(context, coal + 1);
		context.getInput().holdMouse(button);
		context.waitTicks(1);
		over(context, coal);
		context.getInput().releaseMouse(button);
		context.waitTicks(5);
	}

	private static String contents(TestSingleplayerContext world, BlockPos at) {
		return world.getServer().computeOnServer(s -> {
			var player = world.getConnection().getServerPlayer();
			Container block = (Container) player.level().getBlockEntity(at);
			return player.getInventory().countItem(Items.COAL) + " coal in the pack, " + block.countItem(Items.OAK_LOG)
				+ " logs in the block, " + player.containerMenu.getCarried().getCount() + " held";
		});
	}

	private static void over(ClientGameTestContext context, int slot) {
		double[] spot = context.computeOnClient(mc -> {
			var target = mc.player.containerMenu.getSlot(slot);
			double scale = mc.getWindow().getGuiScale();
			return new double[] {(read(mc, "leftPos") + target.x + 8) * scale, (read(mc, "topPos") + target.y + 8) * scale};
		});
		// The first move finds the slot and the second is the drag over it, as a hand's many small ones are.
		for (int nudge = 0; nudge < 3; nudge++) {
			context.getInput().setCursorPos(spot[0] + nudge * 2, spot[1]);
			context.waitTicks(1);
		}
	}

	private static int read(Minecraft mc, String name) {
		try {
			Field field = AbstractContainerScreen.class.getDeclaredField(name);
			field.setAccessible(true);
			return (int) field.get(mc.gui.screen());
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("the container screen has no " + name, e);
		}
	}
}
