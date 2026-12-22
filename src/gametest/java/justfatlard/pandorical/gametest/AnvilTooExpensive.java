package justfatlard.pandorical.gametest;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.rules.WorldRules;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AnvilScreen;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.client.renderer.state.gui.GuiTextRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;

/**
 * An anvil refuses work of 40 levels or more until the rule is turned off, by a mod or an op, the op
 * outranking the mod. Off, the work is priced on the screen, taken for its levels and refused to a
 * player short of them; a stack is refused still, and a lone rename costs 39 either way.
 */
public final class AnvilTooExpensive implements FabricClientGameTest {
	private static final String REFUSED = "Too Expensive!";
	/** Prior work of 63 on the sword and one level of sharpness from a book. */
	private static final int PRICE = 64;

	private final List<String> wrong = new ArrayList<>();

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.runOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				player.setGameMode(GameType.SURVIVAL);
				player.setExperienceLevels(100);
				BlockPos at = player.blockPosition().offset(1, 0, 0);
				s.overworld().setBlockAndUpdate(at, Blocks.ANVIL.defaultBlockState());
				player.openMenu(Blocks.ANVIL.defaultBlockState().getMenuProvider(s.overworld(), at));
			});
			context.waitFor(client -> client.gui.screen() instanceof AnvilScreen && !client.player.hasInfiniteMaterials());

			dearSword(context, server, connection);
			expect("with the rule never touched", shown(context, server, connection), new Shown(true, true, PRICE, REFUSED));

			server.runOnServer(s -> PandoricalApi.rules().tooExpensive(false));
			dearSword(context, server, connection);
			expect("with a mod asking for the cap off", shown(context, server, connection), new Shown(false, false, PRICE, "Enchantment Cost: " + PRICE));
			server.runOnServer(s -> WorldRules.chooseTooExpensive(s, true));
			dearSword(context, server, connection);
			expect("with an op's cap on over a mod's off", shown(context, server, connection), new Shown(true, true, PRICE, REFUSED));
			server.runOnServer(s -> {
				PandoricalApi.rules().tooExpensive(true);
				WorldRules.chooseTooExpensive(s, false);
			});

			// A stack: one book would enchant all of it.
			put(context, server, connection, s -> new ItemStack(Items.CARVED_PUMPKIN, 8), s -> book(s, Enchantments.BINDING_CURSE));
			expect("a stack of pumpkins", shown(context, server, connection), new Shown(true, true, 40, REFUSED));
			put(context, server, connection, s -> {
				ItemStack books = book(s, Enchantments.SHARPNESS);
				books.set(DataComponents.MAX_STACK_SIZE, 16);
				books.setCount(8);
				return books;
			}, s -> book(s, Enchantments.UNBREAKING));
			expect("a stack of books", shown(context, server, connection), new Shown(true, true, 40, REFUSED));
			click(context);
			if (!server.computeOnServer(s -> menu(connection).getSlot(0).getItem().getCount() == 8 && menu(connection).getSlot(1).hasItem()
					&& menu(connection).getCarried().isEmpty())) wrong.add("clicking the refused stack's empty result moved something");

			for (boolean cap : new boolean[] {true, false}) {
				server.runOnServer(s -> WorldRules.chooseTooExpensive(s, cap));
				put(context, server, connection, AnvilTooExpensive::worked, s -> ItemStack.EMPTY);
				type(context, "Excalibur");
				expect("a lone rename with the cap " + (cap ? "on" : "off"), shown(context, server, connection), new Shown(false, false, 39, "Enchantment Cost: 39"));
				type(context, "");
			}

			// A name of only spaces changes nothing, so the server's result is the same as before it.
			dearSword(context, server, connection);
			type(context, " ");
			expect("after a space typed as the name", shown(context, server, connection), new Shown(false, false, PRICE, "Enchantment Cost: " + PRICE));

			server.runOnServer(s -> connection.getServerPlayer().setExperienceLevels(PRICE - 1));
			context.waitTicks(5);
			click(context);
			if (!server.computeOnServer(s -> menu(connection).getCarried().isEmpty() && menu(connection).getSlot(0).hasItem()
					&& connection.getServerPlayer().experienceLevel == PRICE - 1)) wrong.add("a player one level short took the work");

			server.runOnServer(s -> connection.getServerPlayer().setExperienceLevels(PRICE + 6));
			context.waitTicks(5);
			click(context);
			String took = server.computeOnServer(s -> {
				AnvilMenu menu = menu(connection);
				ItemStack held = menu.getCarried();
				return held.getItem() + " sharpness " + level(s, held) + " prior work " + held.getOrDefault(DataComponents.REPAIR_COST, 0)
					+ " levels " + connection.getServerPlayer().experienceLevel + " left in the anvil " + menu.getSlot(0).hasItem() + menu.getSlot(1).hasItem();
			});
			String should = Items.DIAMOND_SWORD + " sharpness 1 prior work 127 levels 6 left in the anvil falsefalse";
			if (!took.equals(should)) wrong.add("taking the work gave " + took + ", not " + should);

			context.runOnClient(client -> client.player.closeContainer());
			if (!wrong.isEmpty()) throw new AssertionError(String.join("; ", wrong));
		} finally {
			PandoricalApi.rules().tooExpensive(true);
		}
		System.out.println("[pandorical test] PASSED AnvilTooExpensive");
	}

	/** What a job comes to: whether the server's and the client's result slots are empty, the price, and what the screen writes. */
	private record Shown(boolean serverRefused, boolean clientRefused, int price, String label) {}

	private void expect(String when, Shown got, Shown want) {
		if (!got.equals(want)) wrong.add(when + ": " + got + ", not " + want);
	}

	private interface Stack {
		ItemStack of(MinecraftServer server);
	}

	private static void dearSword(ClientGameTestContext context, TestServerContext server, TestServerConnection connection) {
		put(context, server, connection, AnvilTooExpensive::worked, s -> book(s, Enchantments.SHARPNESS));
	}

	private static void put(ClientGameTestContext context, TestServerContext server, TestServerConnection connection, Stack left, Stack right) {
		server.runOnServer(s -> {
			menu(connection).getSlot(0).set(ItemStack.EMPTY);
			menu(connection).getSlot(1).set(ItemStack.EMPTY);
		});
		context.waitTicks(3);
		server.runOnServer(s -> {
			menu(connection).getSlot(0).set(left.of(s));
			menu(connection).getSlot(1).set(right.of(s));
		});
		context.waitTicks(5);
	}

	private static ItemStack worked(MinecraftServer server) {
		ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
		sword.set(DataComponents.REPAIR_COST, 63);
		return sword;
	}

	private static ItemStack book(MinecraftServer server, ResourceKey<Enchantment> enchantment) {
		return EnchantmentHelper.createBook(new EnchantmentInstance(server.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(enchantment), 1));
	}

	private static int level(MinecraftServer server, ItemStack stack) {
		return EnchantmentHelper.getItemEnchantmentLevel(server.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SHARPNESS), stack);
	}

	private static AnvilMenu menu(TestServerConnection connection) {
		return (AnvilMenu) connection.getServerPlayer().containerMenu;
	}

	private static void type(ClientGameTestContext context, String name) {
		context.runOnClient(client -> client.gui.screen().children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast)
			.findFirst().orElseThrow().setValue(name));
		context.waitTicks(5);
	}

	private static void click(ClientGameTestContext context) {
		context.runOnClient(client -> client.gameMode.handleContainerInput(client.player.containerMenu.containerId, 2, 0, ContainerInput.PICKUP, client.player));
		context.waitTicks(5);
	}

	private static Shown shown(ClientGameTestContext context, TestServerContext server, TestServerConnection connection) {
		boolean serverRefused = server.computeOnServer(s -> !menu(connection).getSlot(2).hasItem());
		int price = server.computeOnServer(s -> menu(connection).getCost());
		return context.computeOnClient(client -> new Shown(serverRefused, !client.player.containerMenu.getSlot(2).hasItem(), price, label(client)));
	}

	/** The last line the open anvil screen writes: its price, or its refusal. */
	private static String label(Minecraft client) {
		try {
			GuiRenderState drawn = new GuiRenderState();
			Method labels = AnvilScreen.class.getDeclaredMethod("extractLabels", GuiGraphicsExtractor.class);
			labels.setAccessible(true);
			labels.invoke(client.gui.screen(), new GuiGraphicsExtractor(client, drawn, 0, 0));
			Field text = GuiTextRenderState.class.getDeclaredField("text");
			text.setAccessible(true);
			List<String> lines = new ArrayList<>();
			drawn.forEachText(each -> {
				StringBuilder line = new StringBuilder();
				try {
					((FormattedCharSequence) text.get(each)).accept((index, style, codePoint) -> {
						line.appendCodePoint(codePoint);
						return true;
					});
				} catch (IllegalAccessException e) {
					throw new AssertionError(e);
				}
				lines.add(line.toString());
			});
			return lines.isEmpty() ? "" : lines.getLast();
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}
}
