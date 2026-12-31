package justfatlard.pandorical.gametest;

import java.util.ArrayList;
import java.util.List;

import justfatlard.pandorical.api.PandoricalApi;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * A player who is being a blaze: looking out of it they see neither its inside nor its smoke, from outside
 * they see the blaze and not themselves, and with it over, or the blaze not there, both are drawn as ever.
 */
public final class InhabitsAnother implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			world.getServer().waitFor(s -> PandoricalApi.isContentReady(connection.getServerPlayer()));
			int blaze = world.getServer().computeOnServer(s -> {
				var player = connection.getServerPlayer();
				Mob mob = EntityTypes.BLAZE.create(player.level(), EntitySpawnReason.COMMAND);
				mob.setNoAi(true);
				mob.setNoGravity(true);
				var ahead = player.position().add(player.getLookAngle().multiply(1, 0, 1).normalize().scale(3)).add(0, 1, 0);
				mob.snapTo(ahead.x, ahead.y, ahead.z, 0F, 0F);
				player.level().addFreshEntity(mob);
				return mob.getId();
			});
			context.waitFor(client -> client.level.getEntity(blaze) != null);
			context.waitTicks(5);
			List<String> wrong = new ArrayList<>();

			look(context, blaze, CameraType.FIRST_PERSON, true, true, "before", wrong);
			world.getServer().runOnServer(s -> {
				if (!PandoricalApi.disguises().canInhabit(connection.getServerPlayer())) wrong.add("the server thinks this client cannot");
				PandoricalApi.disguises().inhabit(connection.getServerPlayer(), connection.getServerPlayer().level().getEntity(blaze));
			});
			context.waitTicks(5);
			look(context, blaze, CameraType.FIRST_PERSON, false, false, "being it, from inside", wrong);
			look(context, blaze, CameraType.THIRD_PERSON_BACK, true, false, "being it, from outside", wrong);

			world.getServer().runOnServer(s -> connection.getServerPlayer().level().getEntity(blaze).discard());
			context.waitFor(client -> client.level.getEntity(blaze) == null);
			context.runOnClient(client -> {
				if (!drawn(client, client.player)) wrong.add("with the blaze gone they are drawn as nothing");
			});
			world.getServer().runOnServer(s -> PandoricalApi.disguises().inhabit(connection.getServerPlayer(), null));
			context.waitTicks(5);
			context.runOnClient(client -> {
				if (!drawn(client, client.player)) wrong.add("themselves again, and not drawn");
				client.options.setCameraType(CameraType.FIRST_PERSON);
			});
			neverInsideIt(context, world, connection, wrong);
			if (!wrong.isEmpty()) throw new AssertionError(String.join("; ", wrong));
		}
	}

	private static final CameraType BEHIND = CameraType.THIRD_PERSON_BACK, FRONT = CameraType.THIRD_PERSON_FRONT;

	/** From outside there is always something to see: never the inside of the mob, on the ground, by a wall or under a ceiling. */
	private static void neverInsideIt(ClientGameTestContext context, TestSingleplayerContext world, TestServerConnection connection, List<String> wrong) {
		// Nobody's mob, their view is the game's own, small or not.
		stand(context, world, connection, null, 1, List.of());
		for (float pitch : new float[] {0F, 30F}) gamesOwn(context, BEHIND, pitch, 4, wrong);
		gamesOwn(context, FRONT, -30F, 4, wrong);
		stand(context, world, connection, null, 0.1, List.of());
		for (float pitch : new float[] {0F, -30F}) gamesOwn(context, BEHIND, pitch, pitch == 0F ? 3 : -1, wrong);
		gamesOwn(context, FRONT, 30F, -1, wrong);

		int fish = stand(context, world, connection, EntityTypes.SILVERFISH, 0, List.of());
		seen(context, fish, "in the open", BEHIND, 0F, true, wrong);
		seen(context, fish, "in the open", BEHIND, -30F, true, wrong);
		seen(context, fish, "in the open", FRONT, 30F, true, wrong);
		seen(context, fish, "in the open", BEHIND, -85F, false, wrong);

		fish = stand(context, world, connection, EntityTypes.SILVERFISH, 0, List.of(new AABB(-4, 0, -1, 4, 5, -1)));
		seen(context, fish, "its back to a wall", BEHIND, 0F, false, wrong);
		seen(context, fish, "its back to a wall", FRONT, 0F, true, wrong);

		fish = stand(context, world, connection, EntityTypes.SILVERFISH, 0, List.of(new AABB(-6, 1, -6, 6, 1, 6)));
		seen(context, fish, "under a block", BEHIND, 0F, true, wrong);
		int under = fish;
		context.runOnClient(client -> {
			double up = client.gameRenderer.mainCamera().position().y - client.level.getEntity(under).getY();
			if (up > 0.95) wrong.add("under a block, a silverfish is seen from " + up + " up, in the block");
		});

		// Lower than the view would stand.
		fish = stand(context, world, connection, EntityTypes.SILVERFISH, 0, List.of());
		world.getServer().runOnServer(s -> {
			var player = connection.getServerPlayer();
			var slab = Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP);
			for (BlockPos pos : BlockPos.betweenClosed(player.blockPosition().offset(-6, 0, -6), player.blockPosition().offset(6, 0, 6))) player.level().setBlockAndUpdate(pos, slab);
		});
		context.waitTicks(20);
		seen(context, fish, "under slabs", BEHIND, 0F, true, wrong);
		int low = fish;
		context.runOnClient(client -> {
			double up = client.gameRenderer.mainCamera().position().y - client.level.getEntity(low).getY();
			if (up > 0.45) wrong.add("under slabs half a block up, a silverfish is seen from " + up + " up, in the slab");
		});

		int tall = stand(context, world, connection, EntityTypes.ENDERMAN, 0, List.of(new AABB(-6, 3, -6, 6, 3, 6)));
		seen(context, tall, "under a low ceiling", BEHIND, 0F, true, wrong);
		seen(context, tall, "under a low ceiling", BEHIND, 60F, false, wrong);
		context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
	}

	/** On bare stone with these blocks about them, as a mob of this kind and its size; or as nobody, at a size of their own. */
	private static int stand(ClientGameTestContext context, TestSingleplayerContext world, TestServerConnection connection, EntityType<? extends Mob> kind, double own, List<AABB> blocks) {
		int id = world.getServer().computeOnServer(s -> {
			var player = connection.getServerPlayer();
			var level = player.level();
			BlockPos middle = new BlockPos(player.getBlockX(), 200, player.getBlockZ());
			level.getEntitiesOfClass(Mob.class, new AABB(middle).inflate(12)).forEach(Entity::discard);
			for (BlockPos pos : BlockPos.betweenClosed(middle.offset(-7, -1, -7), middle.offset(7, 7, 7))) {
				level.setBlockAndUpdate(pos, (pos.getY() < middle.getY() ? Blocks.STONE : Blocks.AIR).defaultBlockState());
			}
			for (AABB box : blocks) {
				for (BlockPos pos : BlockPos.betweenClosed(middle.offset((int) box.minX, (int) box.minY, (int) box.minZ), middle.offset((int) box.maxX, (int) box.maxY, (int) box.maxZ))) {
					level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
				}
			}
			var at = Vec3.atBottomCenterOf(middle);
			Mob mob = null;
			if (kind != null) {
				mob = kind.create(level, EntitySpawnReason.COMMAND);
				mob.setNoAi(true);
				mob.snapTo(at.x, at.y, at.z, 0F, 0F);
				level.addFreshEntity(mob);
			}
			double size = mob == null ? own : mob.getEyeHeight() / 1.62;
			player.getAttribute(Attributes.SCALE).setBaseValue(size);
			player.getAttribute(Attributes.CAMERA_DISTANCE).setBaseValue(size == 1 ? 4 : 3 / size);
			player.getAbilities().flying = false;
			player.onUpdateAbilities();
			player.teleportTo(level, at.x, at.y, at.z, java.util.Set.of(), 0F, 0F, true);
			PandoricalApi.disguises().inhabit(player, mob);
			return mob == null ? 0 : mob.getId();
		});
		if (id != 0) context.waitFor(client -> client.level.getEntity(id) != null);
		context.waitTicks(20);
		return id;
	}

	private static void gamesOwn(ClientGameTestContext context, CameraType camera, float pitch, double away, List<String> wrong) {
		context.runOnClient(client -> client.options.setCameraType(camera));
		context.getInput().lookAt(0F, pitch);
		context.waitTicks(5);
		context.runOnClient(client -> {
			Vec3 eyes = client.player.getEyePosition(), off = client.gameRenderer.mainCamera().position().subtract(eyes);
			Vec3 way = client.player.getLookAngle().scale(camera == FRONT ? 1 : -1);
			double along = off.dot(way);
			if (off.subtract(way.scale(along)).length() > 1.0E-3 || away > 0 && Math.abs(along - away) > 1.0E-3) {
				wrong.add("nobody but themselves at " + client.player.getScale() + ", looking " + pitch + " from " + camera + ", the view is " + off + " from their eyes");
			}
		});
	}

	private static void seen(ClientGameTestContext context, int id, String where, CameraType camera, float pitch, boolean shown, List<String> wrong) {
		context.runOnClient(client -> client.options.setCameraType(camera));
		context.getInput().lookAt(0F, pitch);
		context.waitTicks(5);
		context.runOnClient(client -> {
			Entity mob = client.level.getEntity(id);
			Vec3 view = client.gameRenderer.mainCamera().position();
			boolean drawn = drawn(client, mob);
			String when = mob.getType() + " " + where + ", looking " + pitch + " from " + camera + ", seen from " + view.subtract(mob.position());
			if (drawn && mob.getBoundingBox().inflate(0.3).contains(view)) wrong.add(when + ": inside it");
			else if (drawn != shown) wrong.add(when + (drawn ? ": drawn, too near to see past" : ": not drawn"));
		});
	}

	private static void look(ClientGameTestContext context, int blaze, CameraType camera, boolean seesIt, boolean seesSelf, String when, List<String> wrong) {
		context.runOnClient(client -> client.options.setCameraType(camera));
		context.waitTicks(5);
		context.runOnClient(client -> {
			client.particleEngine.clearParticles();
			client.level.tickNonPassenger(client.level.getEntity(blaze));
			client.particleEngine.tick();
			boolean smokes = !client.particleEngine.countParticles().endsWith("T 0");
			if (smokes != seesIt) wrong.add(when + ", the blaze " + (smokes ? "smokes" : "gives off no smoke"));
			if (drawn(client, client.level.getEntity(blaze)) != seesIt) wrong.add(when + ", the blaze is " + (seesIt ? "not drawn" : "drawn"));
			if (drawn(client, client.player) != seesSelf) wrong.add(when + ", they are " + (seesSelf ? "not drawn" : "drawn"));
		});
	}

	/** Whether its renderer would draw it, asked with a view that takes in everything. */
	private static boolean drawn(Minecraft client, Entity entity) {
		var at = entity.position();
		Frustum all = new Frustum(new org.joml.Matrix4f(), new org.joml.Matrix4f().ortho(-64, 64, -64, 64, -64, 64));
		all.prepare(at.x, at.y, at.z);
		return client.getEntityRenderDispatcher().shouldRender(entity, all, at.x, at.y, at.z, 1F);
	}
}
