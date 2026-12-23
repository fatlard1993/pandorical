package justfatlard.pandorical.gametest;

import com.mojang.authlib.GameProfile;
import justfatlard.pandorical.api.BlockEntry;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.RelPos;
import justfatlard.pandorical.api.StructurePose;
import justfatlard.pandorical.client.structure.StructureDecks;
import justfatlard.pandorical.client.structure.StructureManager;
import justfatlard.pandorical.structure.StructureRegistry;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Another player on a fast deck is drawn on their spot, however far behind their connection is.
 *
 * <p>They stand near the stern and their position arrives as a slow connection's does, measured
 * against the deck of eight ticks ago, while the ping this client was told is nought. Worked back
 * from that ping they are off the stern, and drawn flying along behind it. And the local player,
 * on the same deck, tells the server the spot they stand on.
 */
public final class DeckmatesKeepUp implements FabricClientGameTest {
	private static final String ID = "pandorical-gametest:deckmates";
	private static final int LATE = 8;
	private static final double SPEED = 0.6;
	private static final int TICKS = 80;
	private static final int SETTLE = 20;
	/** On the deck, which sails towards -z. */
	private static final Vec3 SPOT = new Vec3(0.5, 1, 3.5);
	private static final Vec3 OURS = new Vec3(-1.5, 1, -1.5);

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.waitFor(s -> PandoricalApi.isAvailable(connection.getServerPlayer()));

			Vec3 origin = server.computeOnServer(s -> Vec3.atLowerCornerOf(connection.getServerPlayer().blockPosition().above(30)));
			server.runOnServer(s -> {
				var anchor = new ArmorStand(EntityTypes.ARMOR_STAND, s.overworld());
				anchor.setPos(origin);
				anchor.setNoGravity(true);
				s.overworld().addFreshEntity(anchor);
				List<BlockEntry> deck = new ArrayList<>();
				for (int x = -4; x <= 4; x++) {
					for (int z = -4; z <= 4; z++) deck.add(new BlockEntry(new RelPos(x, 0, z), Blocks.OAK_PLANKS.defaultBlockState()));
				}
				PandoricalApi.structures().spawn(anchor, ID, deck, pose(origin, 0));
				PandoricalApi.structures().setWalkable(ID, true);
			});
			context.waitFor(client -> StructureManager.byId().containsKey(ID) && StructureManager.byId().get(ID).walkable);
			Vec3 ours = origin.add(OURS);
			server.runCommand("tp @a %f %f %f".formatted(ours.x, ours.y, ours.z));
			context.waitTicks(10);

			FakePlayer mate = server.computeOnServer(s -> {
				FakePlayer player = FakePlayer.get(s.overworld(), new GameProfile(UUID.randomUUID(), "Deckmate"));
				player.setPos(origin.add(SPOT));
				connection.getServerPlayer().connection.send(ClientboundPlayerInfoUpdatePacket.createPlayerInitializing(List.of(player)));
				s.overworld().addNewPlayer(player);
				return player;
			});
			context.waitFor(client -> client.level.getEntity(mate.getId()) != null);

			List<String> astray = new ArrayList<>();
			for (int tick = 1; tick <= TICKS; tick++) {
				int now = tick;
				server.runOnServer(s -> {
					PandoricalApi.structures().updatePose(ID, pose(origin, now));
					StructureRegistry.INSTANCE.stand(mate, ID, SPOT);
					mate.setPos(origin.add(SPOT).add(0, 0, -SPEED * Math.max(0, now - LATE)));
				});
				context.waitTick();
				if (tick <= SETTLE) continue;
				Vec3 drawn = context.computeOnClient(client ->
					StructureDecks.toLocal(client.level.getEntity(mate.getId()).position(), StructureManager.byId().get(ID).thisTick()));
				if (drawn.distanceTo(SPOT) > 0.1) astray.add("tick " + tick + ": at " + drawn + " on the deck");
			}
			Vec3 said = server.computeOnServer(s -> StructureRegistry.INSTANCE.standingOn(connection.getServerPlayer(), ID));
			server.runOnServer(s -> {
				s.overworld().removePlayerImmediately(mate, net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
				PandoricalApi.structures().despawn(ID);
			});
			if (!astray.isEmpty()) {
				throw new AssertionError("a deckmate standing at " + SPOT + " was drawn astray on " + astray.size() + " of "
					+ (TICKS - SETTLE) + " ticks; first: " + String.join("; ", astray.subList(0, Math.min(4, astray.size()))));
			}
			if (said == null || said.distanceTo(OURS) > 0.1) {
				throw new AssertionError("the server was told the local player stands at " + said + " on the deck, not " + OURS);
			}
		}
	}

	private static StructurePose pose(Vec3 origin, int tick) {
		return new StructurePose(origin.x, origin.y, origin.z - SPEED * tick, 0);
	}
}
