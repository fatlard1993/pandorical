package justfatlard.pandorical.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import justfatlard.pandorical.api.ComponentBuilder;
import justfatlard.pandorical.api.ComponentType;
import justfatlard.pandorical.api.MenuButtonApi;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.ScreenBuilder;
import justfatlard.pandorical.api.TileMapMarks;
import justfatlard.pandorical.client.component.TileMapComponent;
import justfatlard.pandorical.client.inventory.ClientMenuButtons;
import justfatlard.pandorical.client.screen.PandoricalScreen;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.inventory.CartographyTableScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.inventory.CartographyTableMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

/**
 * A button on the game's own cartography table opens a tile map: the button is there and pressed once,
 * what was in the table comes back, the map asks only for the pictures it needs, moves under the hand,
 * the keys and the wheel, follows a resized window, and lets its pictures go when it closes.
 */
public final class TileMapsMove implements FabricClientGameTest {
	private static final String TYPE = "pandorical-gametest:tile_map";
	private static final Identifier BUTTON = Identifier.fromNamespaceAndPath("pandorical-gametest", "open_map");
	private static final int SIDE = 512;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		Set<String> asked = ConcurrentHashMap.newKeySet();
		List<String> pressed = new CopyOnWriteArrayList<>();
		byte[] picture = picture();
		PandoricalApi.screens().onAction(TYPE, "map", (player, data) -> {
			for (String tile : data.get(ComponentType.TILE_MAP_WANT).split(",")) {
				asked.add(tile);
				String[] at = tile.split("/");
				int x = Integer.parseInt(at[1]);
				PandoricalApi.screens().sendTile(player, PandoricalApi.getOpenScreenId(player.getUUID()), "map",
					Integer.parseInt(at[0]), x, Integer.parseInt(at[2]), x < 0 ? new byte[0] : picture);
			}
		});
		PandoricalApi.menuButtons().add(MenuType.CARTOGRAPHY_TABLE, new MenuButtonApi.MenuButton(BUTTON, "minecraft:filled_map", "Open the test map",
			149, 14, (player, menu) -> true, (player, menu) -> {
				pressed.add("pressed");
				player.closeContainer();
				PandoricalApi.screens().open(player, new ScreenBuilder(TYPE).size(100, 100).component(new ComponentBuilder("map", ComponentType.TILE_MAP)
					.bounds(0, 0, 100, 100).prop(ComponentType.PROP_TILE_MAP_FILL, "true").prop(ComponentType.PROP_TILE_MAP_TITLE, "Overworld")
					.prop(ComponentType.PROP_TILE_MAP_X, "300").prop(ComponentType.PROP_TILE_MAP_Z, "256")
					.prop(ComponentType.PROP_TILE_MAP_LEVELS, "3").prop(ComponentType.PROP_TILE_MAP_SELF, "true")
					.prop(ComponentType.PROP_TILE_MAP_MARKS + "a", TileMapMarks.encode(List.of(
						TileMapMarks.Mark.icon(310, 250, "minecraft:red_banner", -1, "Player0's home"))))).build());
			}));

		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			world.getServer().runOnServer(server -> {
				var player = connection.getServerPlayer();
				BlockPos table = player.blockPosition().north();
				player.level().setBlockAndUpdate(table, Blocks.CARTOGRAPHY_TABLE.defaultBlockState());
				player.openMenu(new SimpleMenuProvider((id, inventory, who) ->
					new CartographyTableMenu(id, inventory, ContainerLevelAccess.create(player.level(), table)), Component.literal("Table")));
				player.containerMenu.getSlot(CartographyTableMenu.ADDITIONAL_SLOT).set(new ItemStack(Items.PAPER, 5));
			});
			context.waitForScreen(CartographyTableScreen.class);
			context.waitTicks(3);
			context.takeScreenshot("cartography-table-button");
			var button = context.computeOnClient(client -> client.gui.screen().children().stream()
				.filter(ClientMenuButtons.MenuButtonWidget.class::isInstance).map(ClientMenuButtons.MenuButtonWidget.class::cast).findFirst().orElse(null));
			check(button != null, "the cartography table has no button on it");
			int guiScale = context.computeOnClient(client -> client.getWindow().getGuiScale());
			context.getInput().setCursorPos((button.getX() + 10) * guiScale, (button.getY() + 9) * guiScale);
			context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
			context.waitForScreen(PandoricalScreen.class);
			context.waitTicks(20);

			check(pressed.size() == 1, "one press reached the server " + pressed.size() + " times");
			int paper = world.getServer().computeOnServer(server -> connection.getServerPlayer().getInventory().countItem(Items.PAPER));
			check(paper == 5, "of 5 paper left in the table, " + paper + " came back");
			check(ask(context, map -> map.picturesHeld()) >= 1, "no picture is on the map");
			check(!asked.isEmpty() && asked.stream().allMatch(tile -> tile.startsWith("0/")), "opening asked for " + asked);
			check(asked.size() <= 12, "opening a small window asked for " + asked.size() + " pictures: " + asked);
			check(ask(context, map -> map.marksHeld().size()) == 1, "the mark did not come");
			context.takeScreenshot("tile-map");

			// Under the hand
			context.getInput().setCursorPos(200, 200);
			context.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
			context.waitTicks(2);
			context.getInput().moveCursor(60 * guiScale, 0);
			context.waitTicks(2);
			context.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
			context.waitTicks(2);
			double dragged = ask(context, TileMapComponent::centreX);
			check(Math.abs(dragged - 240) < 1.5, "dragged 60 to the right from 300, the middle is at " + dragged);

			// By the keys, which must not reach the game
			context.getInput().holdKeyFor(InputConstants.KEY_D, 10);
			context.waitTicks(2);
			check(ask(context, TileMapComponent::centreX) > dragged + 5, "holding D did not move the map");
			context.getInput().pressKey(InputConstants.KEY_SPACE);
			context.waitTicks(2);
			double self = context.computeOnClient(client -> client.player.getX());
			check(Math.abs(ask(context, TileMapComponent::centreX) - self) < 0.01, "Space did not go back to the player");

			// Out, as far as it goes
			for (int i = 0; i < 6; i++) context.getInput().scroll(-1);
			context.waitTicks(30);
			check(ask(context, TileMapComponent::blockSize) == 0.125, "zoomed all the way out a block is " + ask(context, TileMapComponent::blockSize));
			check(asked.stream().anyMatch(tile -> tile.startsWith("3/")), "zoomed out, no wider picture was asked for: " + asked);
			for (int i = 0; i < 6; i++) context.getInput().scroll(1);
			context.waitTicks(30);
			check(ask(context, TileMapComponent::blockSize) == 4, "zoomed all the way in a block is " + ask(context, TileMapComponent::blockSize));

			double before = ask(context, TileMapComponent::centreX);
			context.getInput().resizeWindow(1000, 700);
			context.waitTicks(10);
			check(ask(context, TileMapComponent::centreX) == before, "a resized window moved the map");
			check(context.computeOnClient(client -> map(client).getWidth() == client.getWindow().getGuiScaledWidth()), "the map does not fill the resized window");
			check(ask(context, TileMapComponent::picturesAnswered) >= 1, "a resized window has no pictures");

			context.runOnClient(client -> client.gui.screen().onClose());
			context.waitTicks(3);
			check(context.computeOnClient(client -> !justfatlard.pandorical.client.screen.HeldInput.wanted()), "a closed map still holds the movement keys");
		}
	}

	private static TileMapComponent map(net.minecraft.client.Minecraft client) {
		return (TileMapComponent) ((PandoricalScreen) client.gui.screen()).component("map");
	}

	private static <T> T ask(ClientGameTestContext context, Function<TileMapComponent, T> question) {
		return context.computeOnClient(client -> question.apply(map(client)));
	}

	private static void check(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}

	/** Green checks, so a seam or a picture out of its place shows. */
	private static byte[] picture() {
		BufferedImage image = new BufferedImage(SIDE, SIDE, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < SIDE; y++) for (int x = 0; x < SIDE; x++) {
			image.setRGB(x, y, x == 0 || y == 0 ? 0xFFFF0000 : (x / 16 + y / 16) % 2 == 0 ? 0xFF7FB238 : 0xFF6D9930);
		}
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		try {
			ImageIO.write(image, "png", out);
		} catch (IOException e) {
			throw new AssertionError(e);
		}
		return out.toByteArray();
	}
}
