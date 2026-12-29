package justfatlard.pandorical.gametest;

import justfatlard.pandorical.api.BlockEntry;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.RelPos;
import justfatlard.pandorical.api.StructurePose;
import justfatlard.pandorical.client.structure.StructureDecks;
import justfatlard.pandorical.client.structure.StructureManager;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Getting up off a seat on a moving deck leaves a player at the seat. The server sets them down
 * where the seat is on its own deck, ahead of the one they are drawn on: some blocks along it on a
 * fast one, and inside the boards of one going down, which let them fall.
 */
public final class UpOffASeatOnDeck implements FabricClientGameTest {
	private static final String ID = "pandorical-gametest:seated";
	private static final Vec3 SEAT = new Vec3(0.5, 1, 0.5);
	private static final int SAILED = 20;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.waitFor(s -> PandoricalApi.isAvailable(connection.getServerPlayer()));
			server.runCommand("gamemode survival @a");
			List<String> astray = new ArrayList<>();
			for (Vec3 step : List.of(new Vec3(0, 0, -0.7), new Vec3(0, -0.15, 0), new Vec3(0, 0.15, 0), new Vec3(0.3, -0.1, -0.3))) {
				Vec3 origin = server.computeOnServer(s -> Vec3.atLowerCornerOf(connection.getServerPlayer().blockPosition()).with(net.minecraft.core.Direction.Axis.Y, 120));
				ArmorStand seat = server.computeOnServer(s -> {
					var stand = new ArmorStand(EntityTypes.ARMOR_STAND, s.overworld());
					stand.setPos(origin.add(SEAT));
					stand.setNoGravity(true);
					s.overworld().addFreshEntity(stand);
					List<BlockEntry> deck = new ArrayList<>();
					for (int x = -8; x <= 8; x++) {
						for (int z = -8; z <= 8; z++) deck.add(new BlockEntry(new RelPos(x, 0, z), Blocks.OAK_PLANKS.defaultBlockState()));
					}
					connection.getServerPlayer().teleportTo(origin.x + 0.5, origin.y + 1, origin.z + 0.5);
					PandoricalApi.structures().spawn(stand, ID, deck, new StructurePose(origin.x, origin.y, origin.z, 0));
					PandoricalApi.structures().setWalkable(ID, true);
					return stand;
				});
				context.waitFor(client -> StructureManager.byId().containsKey(ID) && StructureManager.byId().get(ID).walkable);
				server.runOnServer(s -> connection.getServerPlayer().startRiding(seat, true, false));
				context.waitTicks(5);
				for (int tick = 1; tick <= 2 * SAILED; tick++) {
					Vec3 now = origin.add(step.scale(tick));
					boolean up = tick == SAILED;
					server.runOnServer(s -> {
						PandoricalApi.structures().updatePose(ID, new StructurePose(now.x, now.y, now.z, 0));
						seat.setPos(now.add(SEAT));
						if (!up) return;
						// Where a cushion sets its passenger down: on top of itself.
						connection.getServerPlayer().stopRiding();
						connection.getServerPlayer().teleportTo(now.x + SEAT.x, now.y + SEAT.y + 0.25, now.z + SEAT.z);
					});
					context.waitTick();
				}
				Vec3 at = context.computeOnClient(client -> StructureDecks.toLocal(client.player.position(), StructureManager.byId().get(ID).thisTick()));
				System.out.println("[pandorical test] deck moving " + step + ": up off a seat at " + SEAT + ", stood at " + at);
				if (Math.abs(at.y - SEAT.y) > 0.01 || Math.hypot(at.x - SEAT.x, at.z - SEAT.z) > 1) astray.add("moving " + step + ", they are at " + at);
				server.runOnServer(s -> {
					PandoricalApi.structures().despawn(ID);
					seat.discard();
				});
				context.waitTicks(5);
			}
			if (!astray.isEmpty()) throw new AssertionError("up off a seat at " + SEAT + " of a deck: " + String.join("; ", astray));
		}
	}
}
