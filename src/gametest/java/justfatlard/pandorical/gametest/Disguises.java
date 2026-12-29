package justfatlard.pandorical.gametest;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.client.entitymodel.ClientDisguises;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * A server disguises one husk as a pillager and another as a villager, and a Pandorical client
 * draws each as its disguise: that mob's renderer, where the entity stands, with its name and what it
 * holds, the entity's own hitbox untouched. A kind that is not a mob is drawn as the entity itself,
 * and a disguise cleared is drawn as the entity again.
 */
public final class Disguises implements FabricClientGameTest {

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.waitFor(s -> PandoricalApi.isContentReady(connection.getServerPlayer()));
			Pictures.stage(context, server, 6000);

			BlockPos base = server.computeOnServer(s -> Pictures.ground(s.overworld(),
				connection.getServerPlayer().getBlockX(), connection.getServerPlayer().getBlockZ()));
			int[] ids = server.computeOnServer(s -> {
				ServerLevel level = s.overworld();
				Mob pirate = place(level, EntityTypes.HUSK, base, -1.5);
				pirate.setCustomName(Component.literal("Captain Rook"));
				pirate.setCustomNameVisible(true);
				pirate.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
				PandoricalApi.disguises().set(pirate, EntityTypes.PILLAGER);
				Mob farmer = place(level, EntityTypes.HUSK, base, 1.5);
				PandoricalApi.disguises().set(farmer, EntityTypes.VILLAGER);
				Mob boat = place(level, EntityTypes.HUSK, base, 4.5);
				PandoricalApi.disguises().set(boat, EntityTypes.OAK_BOAT);
				return new int[] {pirate.getId(), farmer.getId(), boat.getId()};
			});
			int pirate = ids[0], farmer = ids[1], boat = ids[2];
			check(server.computeOnServer(s -> PandoricalApi.disguises().get((LivingEntity) s.overworld().getEntity(pirate)) == EntityTypes.PILLAGER),
				"the server does not say what the husk was disguised as");
			context.waitFor(client -> ClientDisguises.disguise(pirate) != null && ClientDisguises.disguise(farmer) != null
				&& ClientDisguises.disguise(boat) != null);

			Pictures.look(server, Vec3.atBottomCenterOf(base).add(1.5, 0.8, 5), Vec3.atBottomCenterOf(base).add(1.5, 1.1, 0));
			if (Pictures.wanted()) System.out.println("[pandorical test] picture " + take(context, connection, "disguises").toAbsolutePath());

			// The picture is taken with the HUD hidden, and the game shows no name tag without it.
			context.runOnClient(client -> {
				if (client.gui.hud.isHidden()) client.gui.hud.toggle();
			});
			String drawn = context.computeOnClient(client -> {
				List<String> wrong = new ArrayList<>();
				Entity husk = client.level.getEntity(pirate);
				EntityRenderState state = state(client, pirate);
				if (state.entityType != EntityTypes.PILLAGER) wrong.add("the husk is drawn as " + EntityType.getKey(state.entityType));
				if (Math.abs(state.x - husk.getX()) > 1e-6 || Math.abs(state.z - husk.getZ()) > 1e-6) wrong.add("the pillager is drawn away from the husk");
				if (state.nameTag == null || !state.nameTag.getString().equals("Captain Rook")) wrong.add("the pillager's name is " + state.nameTag);
				if (!(state instanceof net.minecraft.client.renderer.entity.state.ArmedEntityRenderState armed) || armed.rightHandItemStack.isEmpty()) {
					wrong.add("the pillager holds nothing");
				}
				if (husk.getBbHeight() != EntityTypes.HUSK.getDimensions().height()) wrong.add("the disguise moved the hitbox");
				if (state(client, farmer).entityType != EntityTypes.VILLAGER) wrong.add("the second husk is drawn as " + EntityType.getKey(state(client, farmer).entityType));
				if (state(client, boat).entityType != EntityTypes.HUSK) wrong.add("a husk disguised as a boat is drawn as " + EntityType.getKey(state(client, boat).entityType));
				return String.join("; ", wrong);
			});
			check(drawn.isEmpty(), drawn);

			server.runOnServer(s -> PandoricalApi.disguises().clear((LivingEntity) s.overworld().getEntity(pirate)));
			context.waitFor(client -> ClientDisguises.disguise(pirate) == null);
			EntityType<?> cleared = context.computeOnClient(client -> state(client, pirate).entityType);
			check(cleared == EntityTypes.HUSK, "cleared, the husk is drawn as " + EntityType.getKey(cleared));

			// Told to disguise the player whose game it is, their game draws them as they are and plays on.
			context.runOnClient(client -> {
				ClientDisguises.apply(new justfatlard.pandorical.protocol.EntityDisguiseS2C(client.player.getId(), "minecraft:pillager"));
				client.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
			});
			context.waitTicks(5);
			context.runOnClient(client -> {
				check(ClientDisguises.disguise(client.player.getId()) == EntityTypes.PILLAGER, "the disguise never arrived, so this shows nothing");
				client.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
			});
			context.waitTicks(5);
		}
		System.out.println("[pandorical test] PASSED Disguises");
	}

	private static EntityRenderState state(Minecraft client, int id) {
		return client.getEntityRenderDispatcher().extractEntity(client.level.getEntity(id), 1F);
	}

	private static <T extends Mob> T place(ServerLevel level, EntityType<T> type, BlockPos base, double dx) {
		T mob = type.create(level, EntitySpawnReason.COMMAND);
		mob.snapTo(base.getX() + 0.5 + dx, base.getY(), base.getZ() + 0.5, 0F, 0F);
		mob.setYHeadRot(0F);
		mob.setYBodyRot(0F);
		mob.setNoAi(true);
		mob.setPersistenceRequired();
		level.addFreshEntity(mob);
		return mob;
	}

	private static void check(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}

	/** Settled and taken, but left in the run folder: for looking over a change, not for the readme. */
	private static Path take(ClientGameTestContext context, TestServerConnection connection, String name) {
		Pictures.settle(context, connection);
		context.runOnClient(client -> client.gui.hud.getChat().clearMessages(false));
		context.waitTick();
		return context.takeScreenshot(TestScreenshotOptions.of(name).withSize(Pictures.WIDTH, Pictures.HEIGHT).disableCounterPrefix());
	}
}
