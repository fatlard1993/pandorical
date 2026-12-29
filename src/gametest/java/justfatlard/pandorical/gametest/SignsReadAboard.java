package justfatlard.pandorical.gametest;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import justfatlard.pandorical.api.BlockEntry;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.RelPos;
import justfatlard.pandorical.api.StructurePose;
import justfatlard.pandorical.client.structure.StructureManager;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.entity.SignTextSlot;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueOutput;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A sign carried by a structure reads as it did on land: each kind is written on both sides, looked
 * at standing in the world, then looked at from the same spot as part of a structure, and the words
 * in the two pictures are as many and in the same place. Then what becomes of the words when the
 * structure's blocks change, and for somebody who comes up to it later.
 */
public final class SignsReadAboard implements FabricClientGameTest {
	private static final String ID = "pandorical-gametest:signs";
	private static final int HEIGHT = 180;

	private record Kind(String ashore, String aboard, boolean glowing, float yaw) {
		Kind(String block, boolean glowing) {
			this(block, block, glowing, 0);
		}
	}

	private static final List<Kind> KINDS = List.of(
		new Kind("minecraft:oak_sign[rotation=0]", true),
		new Kind("minecraft:oak_sign[rotation=0]", false),
		new Kind("minecraft:oak_wall_sign[facing=south]", true),
		new Kind("minecraft:oak_hanging_sign[rotation=0]", true),
		new Kind("minecraft:oak_wall_hanging_sign[facing=south]", true),
		// Turned about with the structure it is on, which is the same sign seen from the same side.
		new Kind("minecraft:oak_sign[rotation=0]", "minecraft:oak_sign[rotation=8]", true, 180));

	/** How many points of a picture are the words' lime, and their middle. */
	private record Words(int points, double x, double y) {
		boolean like(Words other) {
			return Math.abs(points - other.points) <= other.points / 10 && Math.hypot(x - other.x, y - other.y) <= 3;
		}
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.waitFor(s -> PandoricalApi.isAvailable(connection.getServerPlayer()));
			server.runCommand("gamemode spectator @a");
			server.runCommand("time set 6000");
			BlockPos at = server.computeOnServer(s -> connection.getServerPlayer().blockPosition().atY(HEIGHT));

			List<String> wrong = new ArrayList<>();
			for (Kind kind : KINDS) {
				CompoundTag saved = server.computeOnServer(s -> write(s.overworld(), at, kind));
				Words[] ashore = {look(context, server, at, true), look(context, server, at, false)};
				server.runOnServer(s -> {
					s.overworld().setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
					spawn(s.overworld(), at, kind, saved);
				});
				context.waitFor(client -> StructureManager.byId().containsKey(ID));
				Words[] aboard = {look(context, server, at, true), look(context, server, at, false)};
				for (int side = 0; side < 2; side++) {
					String told = kind + (side == 0 ? " front" : " back") + ": ashore " + ashore[side] + ", aboard " + aboard[side];
					System.out.println("[pandorical test] " + told);
					check(ashore[side].points > 100, "the test cannot read its own sign ashore: " + told);
					if (!aboard[side].like(ashore[side])) wrong.add(told);
				}
				server.runOnServer(s -> PandoricalApi.structures().despawn(ID));
				context.waitFor(client -> !StructureManager.byId().containsKey(ID));
			}
			check(wrong.isEmpty(), "signs aboard do not read as they did ashore: " + String.join("; ", wrong));

			Kind kind = KINDS.getFirst();
			RelPos rel = new RelPos(0, 0, 0);
			BlockState board = server.computeOnServer(s -> state(kind.aboard));
			CompoundTag saved = server.computeOnServer(s -> {
				CompoundTag words = write(s.overworld(), at, kind);
				s.overworld().setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
				spawn(s.overworld(), at, kind, words);
				return words;
			});
			server.runOnServer(s -> PandoricalApi.structures().updateBlocks(ID, List.of(), List.of(),
				Map.of(rel, board.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED, true))));
			check(look(context, server, at, true).points > 100, "a sign loses its words when its block changes state");

			server.runCommand("tp @a %d %d %d".formatted(at.getX() + 600, HEIGHT, at.getZ()));
			context.waitFor(client -> !StructureManager.byId().containsKey(ID));
			check(look(context, server, at, true).points > 100, "somebody who comes up to it later sees the sign blank");

			server.runOnServer(s -> PandoricalApi.structures().updateBlocks(ID, List.of(new BlockEntry(rel, board)), List.of(), Map.of()));
			check(look(context, server, at, true).points == 0, "a new blank sign wears the old one's words");
			server.runOnServer(s -> PandoricalApi.structures().updateBlocks(ID,
				List.of(PandoricalApi.structures().drawings().entry(rel, board, saved)), List.of(), Map.of()));
			check(look(context, server, at, true).points > 100, "words written on a sign already aboard are not seen");
			server.runOnServer(s -> PandoricalApi.structures().updateBlocks(ID, List.of(), List.of(rel), Map.of()));
			check(look(context, server, at, true).points == 0, "a sign's words outlive the sign");
		}
	}

	private static BlockState state(String block) {
		try {
			return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK, block, false).blockState();
		} catch (CommandSyntaxException e) {
			throw new AssertionError(block, e);
		}
	}

	/** The sign put up in the world, and the block entity data saved with it. */
	private static CompoundTag write(ServerLevel level, BlockPos at, Kind kind) {
		level.setBlock(at, state(kind.ashore), 2);
		SignBlockEntity sign = (SignBlockEntity) level.getBlockEntity(at);
		for (SignTextSlot side : SignTextSlot.values()) {
			// Longer on the front, so the two sides are told apart.
			Component line = Component.literal(side == SignTextSlot.FRONT ? "HOMEWARD" : "BACK");
			List<Component> lines = List.of(line, line, line, line);
			sign.setText(new SignText(lines, lines, DyeColor.LIME, kind.glowing), side);
		}
		TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
		sign.saveWithId(output);
		return output.buildResult();
	}

	private static void spawn(ServerLevel level, BlockPos at, Kind kind, CompoundTag saved) {
		ArmorStand anchor = new ArmorStand(EntityTypes.ARMOR_STAND, level);
		anchor.setPos(at.getX() + 0.5, at.getY() - 4, at.getZ() + 0.5);
		anchor.setNoGravity(true);
		anchor.setInvisible(true);
		level.addFreshEntity(anchor);
		BlockEntry entry = PandoricalApi.structures().drawings().entry(new RelPos(0, 0, 0), state(kind.aboard), saved);
		int over = kind.yaw == 0 ? 0 : 1;
		PandoricalApi.structures().spawn(anchor, ID, List.of(entry), new StructurePose(at.getX() + over, at.getY(), at.getZ() + over, kind.yaw));
	}

	private static Words look(ClientGameTestContext context, TestServerContext server, BlockPos at, boolean front) {
		server.runCommand("tp @a %s %s %s %d 0".formatted(at.getX() + 0.5, at.getY() - 1.1, at.getZ() + (front ? 2.2 : -1.2), front ? 180 : 0));
		context.waitTicks(15);
		Path shot = context.takeScreenshot("sign");
		try {
			BufferedImage image = ImageIO.read(shot.toFile());
			long x = 0, y = 0;
			int points = 0;
			for (int px = 0; px < image.getWidth(); px++) for (int py = 0; py < image.getHeight(); py++) {
				int rgb = image.getRGB(px, py), red = rgb >> 16 & 0xFF, green = rgb >> 8 & 0xFF, blue = rgb & 0xFF;
				if (green - red < 15 || green - blue < 40) continue;
				points++;
				x += px;
				y += py;
			}
			return points == 0 ? new Words(0, 0, 0) : new Words(points, (double) x / points, (double) y / points);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static void check(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}
}
