package justfatlard.pandorical.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;

/**
 * A drag, and a shift double click, reach slots holding more than the item's own limit, which only
 * a server that stacks deeper can have filled. This server does not, so what a drag asks for is
 * read from the screen while the button is held.
 */
public final class DeepStacksDrag implements FabricClientGameTest {
	private static final int LEFT = InputConstants.MOUSE_BUTTON_LEFT;
	private final List<String> wrong = new ArrayList<>();

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			// held, already in each of the four slots, what is in them, slots taken, left on the cursor
			drag(context, world, "eggs over deep eggs", 64, 40, Items.EGG, 4, 0);
			drag(context, world, "a deep stack over empty slots", 200, 0, Items.EGG, 4, 0);
			drag(context, world, "eggs over a few eggs", 8, 4, Items.EGG, 4, 0);
			drag(context, world, "eggs over a usual full stack", 8, 16, Items.EGG, 4, 8);
			drag(context, world, "eggs over deep snowballs", 64, 40, Items.SNOWBALL, 0, 64);
			doubleClick(context, world);
		}
		context.waitTicks(10);
		if (!wrong.isEmpty()) throw new AssertionError(String.join("; ", wrong));
	}

	private void drag(ClientGameTestContext context, TestSingleplayerContext world, String what, int held, int already, Item in, int taken, int left) {
		open(context, world, already, in);
		world.getServer().runOnServer(s -> {
			var player = world.getConnection().getServerPlayer();
			player.containerMenu.setCarried(new ItemStack(Items.EGG, held));
			player.containerMenu.broadcastFullState();
		});
		context.waitTicks(5);
		at(context, 0, 0);
		context.getInput().holdMouse(LEFT);
		// A slot is taken as the mouse moves over it, so the first needs a move of its own.
		for (int slot = 0; slot < 4; slot++) at(context, slot, 3);
		String got = context.computeOnClient(mc -> ((Collection<?>) read(mc, "quickCraftSlots")).size() + " slots, " + read(mc, "quickCraftingRemainder") + " left");
		context.getInput().releaseMouse(LEFT);
		context.waitTicks(3);
		// With no slot taken the game never works out what is left.
		String want = taken + " slots, " + left + " left";
		if (taken == 0 ? !got.startsWith("0 slots") : !got.equals(want)) wrong.add(what + ": " + got + ", not " + want);
		close(context, world);
	}

	private void doubleClick(ClientGameTestContext context, TestSingleplayerContext world) {
		open(context, world, 40, Items.EGG);
		// With an empty hand the second click forgets what the first one moved, and gathers nothing.
		world.getServer().runOnServer(s -> {
			var menu = world.getConnection().getServerPlayer().containerMenu;
			menu.setCarried(new ItemStack(Items.STICK));
			menu.broadcastFullState();
		});
		context.waitTicks(5);
		at(context, 0, 0);
		// Sent to the screen itself: the test framework's own clicks never say that shift is down.
		for (boolean second : List.of(false, true)) {
			context.runOnClient(mc -> {
				var over = mc.player.containerMenu.getSlot(0);
				var click = new MouseButtonEvent((int) read(mc, "leftPos") + over.x + 8, (int) read(mc, "topPos") + over.y + 8, new MouseButtonInfo(LEFT, InputConstants.MOD_SHIFT));
				mc.gui.screen().mouseClicked(click, second);
				mc.gui.screen().mouseReleased(click);
			});
		}
		context.waitTicks(10);
		int left = context.computeOnClient(mc -> {
			int count = 0;
			for (int slot = 0; slot < 27; slot++) count += mc.player.containerMenu.getSlot(slot).getItem().getCount();
			return count;
		});
		if (left != 0) wrong.add("shift double click left " + left + " of 160 eggs in the chest");
		close(context, world);
	}

	private static void open(ClientGameTestContext context, TestSingleplayerContext world, int already, Item in) {
		world.getServer().runOnServer(s -> {
			var player = world.getConnection().getServerPlayer();
			player.getInventory().clearContent();
			BlockPos pos = player.blockPosition().above(3);
			player.level().setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
			player.level().setBlockAndUpdate(pos, Blocks.CHEST.defaultBlockState());
			ChestBlockEntity chest = (ChestBlockEntity) player.level().getBlockEntity(pos);
			for (int slot = 0; slot < 4 && already > 0; slot++) {
				chest.setItem(slot, new ItemStack(in));
				// Past the item's limit, as setItem would not leave it.
				chest.getItem(slot).setCount(already);
			}
			player.openMenu(chest);
		});
		context.waitFor(mc -> mc.gui.screen() instanceof AbstractContainerScreen<?>);
		context.waitTicks(5);
	}

	private static void close(ClientGameTestContext context, TestSingleplayerContext world) {
		world.getServer().runOnServer(s -> {
			var player = world.getConnection().getServerPlayer();
			player.containerMenu.setCarried(ItemStack.EMPTY);
			player.closeContainer();
		});
		context.waitFor(mc -> mc.gui.screen() == null);
		context.waitTicks(3);
	}

	private static void at(ClientGameTestContext context, int slot, int aside) {
		double[] spot = context.computeOnClient(mc -> {
			var over = mc.player.containerMenu.getSlot(slot);
			double scale = mc.getWindow().getGuiScale();
			return new double[] {((int) read(mc, "leftPos") + over.x + 8 + aside) * scale, ((int) read(mc, "topPos") + over.y + 8) * scale};
		});
		context.getInput().setCursorPos(spot[0], spot[1]);
		context.waitTicks(2);
	}

	private static Object read(Minecraft mc, String name) {
		try {
			Field field = AbstractContainerScreen.class.getDeclaredField(name);
			field.setAccessible(true);
			return field.get(mc.gui.screen());
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("the container screen has no " + name, e);
		}
	}
}
