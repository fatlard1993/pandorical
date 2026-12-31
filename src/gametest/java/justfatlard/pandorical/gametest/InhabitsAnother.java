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
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;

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
			if (!wrong.isEmpty()) throw new AssertionError(String.join("; ", wrong));
		}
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
