package justfatlard.pandorical.gametest;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.client.renderer.HeadRingLayer;
import justfatlard.pandorical.client.renderer.HeadRingStore;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

/**
 * A ring set on a mob is drawn round its head and gone when cleared, on one whose model has a head and one whose has none;
 * it comes back when the mob does; and there is not a mob in the game with nowhere to wear one.
 */
public final class HeadRings implements FabricClientGameTest {
	/** Nothing in a plain meadow is this colour, so what is counted is the ring. */
	private static final Identifier LOUD = Identifier.withDefaultNamespace("textures/block/magenta_concrete.png");

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.waitFor(s -> PandoricalApi.isContentReady(connection.getServerPlayer()));
			Pictures.stage(context, server, 6000);
			everyMobHasSomewhereToWearOne(context);

			BlockPos base = server.computeOnServer(s -> Pictures.ground(s.overworld(),
				connection.getServerPlayer().getBlockX(), connection.getServerPlayer().getBlockZ()));
			for (EntityType<? extends Mob> type : List.of(EntityTypes.COW, EntityTypes.SLIME, EntityTypes.SNOW_GOLEM)) drawn(context, server, base, type);
			for (EntityType<? extends Mob> type : List.of(EntityTypes.HORSE, EntityTypes.GOAT, EntityTypes.HOGLIN, EntityTypes.CAMEL)) sitsOnTop(context, server, base, type);
			comesBack(context, server, base);
		}
		System.out.println("[pandorical test] PASSED HeadRings");
	}

	private static void everyMobHasSomewhereToWearOne(ClientGameTestContext context) {
		String wrong = context.computeOnClient(client -> {
			List<String> none = new ArrayList<>(), worn = new ArrayList<>();
			for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
				// These tests' own creature has no model to look at until a server sends it one.
				if (EntityType.getKey(type).getNamespace().equals("pandorical-gametest")) continue;
				if (!(type.create(client.level, EntitySpawnReason.LOAD) instanceof Mob mob)) continue;
				if (!(client.getEntityRenderDispatcher().getRenderer(mob) instanceof LivingEntityRenderer<?, ?, ?> renderer)) continue;
				HeadRingLayer.Head head = HeadRingLayer.headOf(renderer.getModel().root());
				if (head == null) none.add(EntityType.getKey(type).getPath());
				else worn.add(EntityType.getKey(type).getPath() + " " + head.path() + "#" + head.cube());
			}
			System.out.println("[pandorical test] worn on " + worn);
			return worn.size() < 70 ? "only " + worn.size() + " mobs were looked at" : none.isEmpty() ? "" : "nowhere to wear one: " + none;
		});
		check(wrong.isEmpty(), wrong);
	}

	private static void drawn(ClientGameTestContext context, TestServerContext server, BlockPos base, EntityType<? extends Mob> type) {
		String name = EntityType.getKey(type).getPath();
		int id = place(server, base, type);
		Pictures.look(server, Vec3.atBottomCenterOf(base).add(0, 0.6, 2.6), Vec3.atBottomCenterOf(base).add(0, 1, 0));
		context.waitTicks(20);
		int before = loud(context, "ring-" + name + "-none");
		server.runOnServer(s -> PandoricalApi.headRings().set(s.overworld().getEntity(id), LOUD));
		context.waitFor(client -> HeadRingStore.get(id) != null);
		int on = loud(context, "ring-" + name + "-worn");
		server.runOnServer(s -> PandoricalApi.headRings().clear(s.overworld().getEntity(id)));
		context.waitFor(client -> HeadRingStore.get(id) == null);
		int after = loud(context, "ring-" + name + "-cleared");
		check(before == 0 && after == 0, name + " shows " + before + " pixels of ring before one is set and " + after + " after it is cleared");
		check(on > 200, name + " with a ring on shows " + on + " pixels of it");
		server.runOnServer(s -> s.overworld().getEntity(id).discard());
		context.waitTicks(3);
	}

	/** Heads that slope, and one on a long neck: seen from in front, level with its eyes, a ring lies across it, not round its face or its neck. */
	private static void sitsOnTop(ClientGameTestContext context, TestServerContext server, BlockPos base, EntityType<? extends Mob> type) {
		String name = EntityType.getKey(type).getPath();
		int id = place(server, base, type);
		double eyes = server.computeOnServer(s -> {
			PandoricalApi.headRings().set(s.overworld().getEntity(id), LOUD);
			return s.overworld().getEntity(id).getEyeY() - base.getY();
		});
		Pictures.look(server, Vec3.atBottomCenterOf(base).add(0, eyes, 4), Vec3.atBottomCenterOf(base).add(0, eyes, 0));
		context.waitFor(client -> HeadRingStore.get(id) != null);
		context.waitTicks(20);
		int[] seen = where(context, "ring-" + name + "-in-front");
		check(seen[0] > 200, name + " shows " + seen[0] + " pixels of its ring from in front");
		check((seen[4] - seen[3]) * 4 < (seen[2] - seen[1]) * 3, name + "'s ring is " + (seen[2] - seen[1]) + " wide and " + (seen[4] - seen[3]) + " tall from in front: it frames the face");
		// A hoglin carries its whole head lower than the game says its eyes are.
		check(type == EntityTypes.HOGLIN || (seen[3] + seen[4]) / 2 < seen[5] / 2 + seen[5] / 20, name + "'s ring is below its eyes, " + (seen[3] + seen[4]) / 2 + " down a picture of " + seen[5]);
		server.runOnServer(s -> s.overworld().getEntity(id).discard());
		context.waitTicks(3);
	}

	/** Out of a player's sight and back in it, nothing is sent again but by the server. */
	private static void comesBack(ClientGameTestContext context, TestServerContext server, BlockPos base) {
		int id = place(server, base, EntityTypes.COW);
		server.runOnServer(s -> PandoricalApi.headRings().set(s.overworld().getEntity(id), LOUD));
		context.waitFor(client -> HeadRingStore.get(id) != null);
		server.runOnServer(s -> s.overworld().getEntity(id).teleportTo(base.getX() + 0.5, base.getY() + 1000, base.getZ() + 0.5));
		server.runCommand("tp @a " + (base.getX() + 400) + " 200 " + base.getZ());
		context.waitFor(client -> client.level.getEntity(id) == null);
		check(context.computeOnClient(client -> HeadRingStore.get(id)) == null, "the ring of a mob out of sight is still kept");
		boolean loaded = server.computeOnServer(s -> s.overworld().getEntity(id) != null);
		check(loaded, "the cow went to sleep, so coming back would show nothing");
		server.runCommand("tp @a " + base.getX() + " " + (base.getY() + 3) + " " + base.getZ());
		server.runOnServer(s -> s.overworld().getEntity(id).teleportTo(base.getX() + 0.5, base.getY(), base.getZ() + 0.5));
		context.waitFor(client -> client.level.getEntity(id) != null);
		context.waitTicks(5);
		check(context.computeOnClient(client -> HeadRingStore.get(id)) != null, "a mob back in sight has lost its ring");
	}

	private static int place(TestServerContext server, BlockPos base, EntityType<? extends Mob> type) {
		return server.computeOnServer(s -> {
			ServerLevel level = s.overworld();
			level.getChunkSource().addTicketWithRadius(net.minecraft.server.level.TicketType.FORCED, net.minecraft.world.level.ChunkPos.containing(base), 2);
			Mob mob = type.create(level, EntitySpawnReason.COMMAND);
			if (mob instanceof net.minecraft.world.entity.monster.cubemob.Slime slime) slime.setSize(2, true);
			mob.snapTo(base.getX() + 0.5, base.getY(), base.getZ() + 0.5, 0F, 0F);
			mob.setYHeadRot(0F);
			mob.setYBodyRot(0F);
			mob.setNoAi(true);
			mob.setNoGravity(true);
			mob.setPersistenceRequired();
			level.addFreshEntity(mob);
			return mob.getId();
		});
	}

	/** How many pixels of a picture taken now are the ring's colour. */
	private static int loud(ClientGameTestContext context, String name) {
		return where(context, name)[0];
	}

	/** How many, the furthest left, right, up and down of them, and how tall the picture is. */
	private static int[] where(ClientGameTestContext context, String name) {
		context.waitTicks(3);
		try {
			BufferedImage shot = ImageIO.read(context.takeScreenshot(name).toFile());
			int[] found = {0, shot.getWidth(), 0, shot.getHeight(), 0, shot.getHeight()};
			for (int x = 0; x < shot.getWidth(); x++) for (int y = 0; y < shot.getHeight(); y++) {
				int rgb = shot.getRGB(x, y), red = rgb >> 16 & 255, green = rgb >> 8 & 255, blue = rgb & 255;
				if (red <= green * 2 || blue <= green * 2 || red <= 50) continue;
				found[0]++;
				found[1] = Math.min(found[1], x);
				found[2] = Math.max(found[2], x);
				found[3] = Math.min(found[3], y);
				found[4] = Math.max(found[4], y);
			}
			return found;
		} catch (IOException unread) {
			throw new AssertionError(unread);
		}
	}

	private static void check(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}
}
