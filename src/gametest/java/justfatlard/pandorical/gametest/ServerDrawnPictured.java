package justfatlard.pandorical.gametest;

import com.mojang.authlib.GameProfile;
import justfatlard.pandorical.api.BlockEntry;
import justfatlard.pandorical.api.ComponentBuilder;
import justfatlard.pandorical.api.HudBuilder;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.RelPos;
import justfatlard.pandorical.api.StructurePose;
import justfatlard.pandorical.api.VanillaHudElement;
import justfatlard.pandorical.rules.WorldRules;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The docs' pictures of the world: a server's drawing over a field, a hat of anything, a torch
 * lighting the way it is carried, effect timers and faces in chat. Only with {@code -Ppictures}.
 */
public final class ServerDrawnPictured implements FabricClientGameTest {
	private static final String MOD = "pandorical-gametest";
	private static final String RAFT = "pandorical-gametest:pictured-raft";
	private static final String FRAME = "#8C5AC6";
	/** Made-up players, each with an id the game gives a different face. */
	static final List<String> NAMES = List.of("Juniper", "Maple", "Oakley", "Wren");
	static final long[] FACES = {2, 7, 12, 14};

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Pictures.wanted()) return;
		try (TestSingleplayerContext world = Pictures.world(context, 1L)) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			Pictures.stage(context, server, Pictures.MORNING);
			server.waitFor(s -> PandoricalApi.isAvailable(connection.getServerPlayer()));

			BlockPos field = server.computeOnServer(s -> {
				BlockPos spawn = connection.getServerPlayer().blockPosition();
				BlockPos open = Pictures.flattest(s.overworld(), spawn, "minecraft:plains", 512, 24);
				return open != null ? open : spawn;
			});
			Pictures.look(server, Vec3.atBottomCenterOf(field).add(0, 6, -8), Vec3.atBottomCenterOf(field));
			Pictures.settle(context, connection);
			BlockPos stand = server.computeOnServer(s -> {
				Pictures.clearAround(s.overworld(), field, 14, 10);
				return field.atY(PointingPictured.level(s.overworld(), field, 14));
			});
			server.runCommand("difficulty peaceful");
			server.runCommand("gamemode survival @a");
			standAt(context, server, connection, stand, -20);

			drawn(context, server, connection, stand);
			hat(context, server, connection);
			torch(context, server, connection);
			timers(context, server, connection);
			chat(context, server, connection);
		}
	}

	/** Everything over the grass sent by the server: two panels, a bar for the hunger bar, chests marked, a raft. */
	private static void drawn(ClientGameTestContext context, TestServerContext server, TestServerConnection connection, BlockPos stand) {
		showHud(context, true);
		UUID anchor = server.computeOnServer(s -> {
			ServerPlayer player = connection.getServerPlayer();
			ServerLevel level = s.overworld();
			List<BlockPos> chests = new ArrayList<>();
			for (int i = 0; i < 3; i++) {
				BlockPos at = Pictures.ground(level, stand.getX() + 5 + i * 2, stand.getZ() + 5);
				level.setBlockAndUpdate(at, Blocks.CHEST.defaultBlockState());
				chests.add(at);
			}
			PandoricalApi.chestOverlays().replace(player, Identifier.withDefaultNamespace("entity/chest/christmas"), chests);

			ArmorStand holds = new ArmorStand(EntityTypes.ARMOR_STAND, level);
			holds.setPos(stand.getX() - 1, stand.getY() + 4, stand.getZ() + 12);
			holds.setNoGravity(true);
			holds.setInvisible(true);
			level.addFreshEntity(holds);
			PandoricalApi.structures().spawn(holds, RAFT, raft(),
				new StructurePose(stand.getX() - 1, stand.getY() + 4.5, stand.getZ() + 12, 25F));

			PandoricalApi.hud().show(player, mail().build());
			PandoricalApi.hud().show(player, prompt().build());
			PandoricalApi.hud().show(player, rations().build());
			PandoricalApi.hud().hideVanillaElements(player, MOD, List.of(VanillaHudElement.FOOD_BAR));
			PandoricalApi.camera().setPerspective(player, "third_person_back");
			PandoricalApi.camera().setDistance(player, 7F);
			return holds.getUUID();
		});
		context.waitTicks(20);
		Pictures.shoot(context, connection, "server-drawn");

		server.runOnServer(s -> {
			ServerPlayer player = connection.getServerPlayer();
			for (String overlay : List.of("mail", "prompt", "rations")) PandoricalApi.hud().hide(player, MOD + ":" + overlay);
			PandoricalApi.hud().restoreVanillaElements(player, MOD);
			PandoricalApi.structures().despawn(RAFT);
			s.overworld().getEntity(anchor).discard();
		});
	}

	private static void hat(ClientGameTestContext context, TestServerContext server, TestServerConnection connection) {
		showHud(context, false);
		server.runOnServer(s -> {
			WorldRules.chooseWearAnything(s, true);
			ServerPlayer player = connection.getServerPlayer();
			player.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.JUKEBOX));
			PandoricalApi.camera().setPerspective(player, "third_person_front");
			PandoricalApi.camera().setDistance(player, 2.6F);
		});
		server.runCommand("execute as @a run hat");
		context.waitFor(client -> client.player.getItemBySlot(EquipmentSlot.HEAD).is(Items.JUKEBOX));
		Pictures.shoot(context, connection, "hat-of-anything");
		server.runCommand("execute as @a run hat");
	}

	private static void torch(ClientGameTestContext context, TestServerContext server, TestServerConnection connection) {
		server.runOnServer(s -> {
			ServerPlayer player = connection.getServerPlayer();
			player.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.TORCH));
			PandoricalApi.camera().setPerspective(player, "third_person_back");
			PandoricalApi.camera().setDistance(player, 5F);
		});
		server.runCommand("time set 18000");
		context.waitTicks(20);
		Pictures.shoot(context, connection, "dynamic-lights");
		server.runCommand("time set " + Pictures.MORNING);
		server.runOnServer(s -> connection.getServerPlayer().setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY));
	}

	private static void timers(ClientGameTestContext context, TestServerContext server, TestServerConnection connection) {
		showHud(context, true);
		server.runOnServer(s -> PandoricalApi.camera().reset(connection.getServerPlayer()));
		for (String effect : List.of("speed 480 1", "regeneration 24 0", "fire_resistance 95 0", "night_vision infinite 0", "poison 14 0", "slowness 40 2")) {
			server.runCommand("effect give @a minecraft:" + effect);
		}
		// Long enough for the short ones to be part spent.
		context.waitTicks(100);
		Pictures.shoot(context, connection, "effect-timers");
		server.runCommand("effect clear @a");
	}

	/** Four made-up players talking: listed to the client as anyone online is, their lines as a server's chat format writes them. */
	private static void chat(ClientGameTestContext context, TestServerContext server, TestServerConnection connection) {
		server.runOnServer(s -> {
			List<ServerPlayer> online = new ArrayList<>();
			for (int i = 0; i < NAMES.size(); i++) {
				online.add(FakePlayer.get(s.overworld(), new GameProfile(new UUID(FACES[i], 0), NAMES.get(i))));
			}
			connection.getServerPlayer().connection.send(ClientboundPlayerInfoUpdatePacket.createPlayerInitializing(online));
		});
		connection.waitForClientboundPackets();
		Pictures.settle(context, connection);
		String[][] said = {
			{"Juniper", "the bridge is finished, come and see"},
			{"Oakley", "on my way, bringing lanterns"},
			{"Wren", "who left a boat on the roof"},
			{"Maple", "that was for the view"},
		};
		context.runOnClient(client -> client.gui.hud.getChat().clearMessages(false));
		server.runOnServer(s -> {
			for (String[] line : said) {
				connection.getServerPlayer().sendSystemMessage(Component.literal("<" + line[0] + "> " + line[1]));
			}
		});
		context.waitTicks(10);
		// Not through Pictures.shoot, which clears the chat first.
		context.takeScreenshot(TestScreenshotOptions.of("faces-in-chat").withSize(Pictures.WIDTH, Pictures.HEIGHT).disableCounterPrefix());
	}

	private static List<BlockEntry> raft() {
		List<BlockEntry> blocks = new ArrayList<>();
		for (int x = -2; x <= 2; x++) {
			for (int z = -1; z <= 1; z++) {
				boolean edge = Math.abs(x) == 2 || Math.abs(z) == 1;
				blocks.add(new BlockEntry(new RelPos(x, 0, z), (edge ? Blocks.OAK_LOG : Blocks.OAK_PLANKS).defaultBlockState()));
			}
		}
		blocks.add(new BlockEntry(new RelPos(0, 1, 0), Blocks.SEA_LANTERN.defaultBlockState()));
		blocks.add(new BlockEntry(new RelPos(-2, 1, -1), Blocks.OAK_FENCE.defaultBlockState()));
		blocks.add(new BlockEntry(new RelPos(2, 1, -1), Blocks.OAK_FENCE.defaultBlockState()));
		return blocks;
	}

	private static HudBuilder mail() {
		HudBuilder hud = new HudBuilder(MOD + ":mail").anchor("top_right").offset(6, 6);
		hud.component(panel("back", 104, 46));
		hud.component(text("title", 6, 6, 92, "Village post", "#FFFFFF"));
		hud.component(new ComponentBuilder("rule", "sprite").bounds(6, 17, 92, 1).prop("color", FRAME));
		hud.component(new ComponentBuilder("letter", "item_icon").bounds(6, 23, 16, 16)
			.prop("item_id", "minecraft:written_book").prop("item_count", "3"));
		hud.component(text("unread", 28, 27, 70, "3 unread", "#FFD24A"));
		return hud;
	}

	private static HudBuilder prompt() {
		HudBuilder hud = new HudBuilder(MOD + ":prompt").anchor("center").offset(0, 40);
		hud.component(panel("back", 150, 20));
		hud.component(text("words", 0, 6, 150, "Press G to read your mail", "#FFFFFF").prop("align", "center"));
		return hud;
	}

	private static HudBuilder rations() {
		HudBuilder hud = new HudBuilder(MOD + ":rations").anchor("bottom_center").offset(10, 46);
		hud.component(new ComponentBuilder("track", "sprite").bounds(0, 0, 81, 7).prop("color", "#FF1A1A1F"));
		hud.component(new ComponentBuilder("fill", "sprite").bounds(1, 1, 52, 5).prop("color", "#FFD24A"));
		hud.component(text("words", 0, -11, 81, "Rations 13/20", "#FFFFFF"));
		return hud;
	}

	private static ComponentBuilder panel(String id, int width, int height) {
		return new ComponentBuilder(id, "panel").bounds(0, 0, width, height)
			.prop("background", "#CC1A1A1F").prop("border", "flat").prop("border_color", FRAME);
	}

	private static ComponentBuilder text(String id, int x, int y, int width, String words, String color) {
		return new ComponentBuilder(id, "text").bounds(x, y, width, 10)
			.prop("text", words).prop("color", color).prop("shadow", "true");
	}

	private static void showHud(ClientGameTestContext context, boolean shown) {
		context.runOnClient(client -> {
			if (client.gui.hud.isHidden() == shown) client.gui.hud.toggle();
		});
	}

	private static void standAt(ClientGameTestContext context, TestServerContext server, TestServerConnection connection, BlockPos at, float yaw) {
		server.runCommand("tp @a %d %d %d %.1f 4".formatted(at.getX(), at.getY(), at.getZ(), yaw));
		connection.waitForClientboundPackets();
		context.waitTicks(10);
	}
}
