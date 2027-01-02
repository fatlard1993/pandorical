package justfatlard.pandorical.gametest;

import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.client.renderer.ChestOverlayStore;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * A chest mark is drawn only in the world it was sent in: one sent in the overworld does not
 * brand the chest at the same place in the nether, one sent in the nether does not follow the
 * player home, and the overworld's is still there when the player comes back.
 */
public final class ChestMarksByWorld implements FabricClientGameTest {
	private static final Identifier OVERWORLD_MARK = Identifier.parse("minecraft:entity/chest/christmas");
	private static final Identifier NETHER_MARK = Identifier.parse("minecraft:entity/chest/trapped");
	private static final Identifier LOOK = Identifier.parse("minecraft:block/barrel");

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.waitFor(s -> PandoricalApi.isAvailable(connection.getServerPlayer()));
			server.runCommand("gamemode spectator @a");

			BlockPos home = server.computeOnServer(s -> connection.getServerPlayer().blockPosition());
			BlockPos chest = home.east(2);

			server.runOnServer(s -> PandoricalApi.chestOverlays().add(connection.getServerPlayer(), OVERWORLD_MARK, List.of(chest)));
			context.waitFor(client -> OVERWORLD_MARK.equals(ChestOverlayStore.get(chest)));

			server.runCommand("execute in minecraft:the_nether run tp @a " + home.getX() + " 100 " + home.getZ());
			context.waitFor(client -> client.level.dimension().equals(Level.NETHER));
			context.waitTicks(5);
			check(context.computeOnClient(client -> ChestOverlayStore.get(chest)) == null,
				"a chest mark sent in the overworld was drawn at the same place in the nether");

			server.runOnServer(s -> PandoricalApi.chestOverlays().add(connection.getServerPlayer(), NETHER_MARK, List.of(chest)));
			context.waitFor(client -> NETHER_MARK.equals(ChestOverlayStore.get(chest)));

			server.runCommand("execute in minecraft:overworld run tp @a " + home.getX() + " " + home.getY() + " " + home.getZ());
			context.waitFor(client -> client.level.dimension().equals(Level.OVERWORLD));
			context.waitTicks(5);
			Identifier back = context.computeOnClient(client -> ChestOverlayStore.get(chest));
			check(OVERWORLD_MARK.equals(back),
				"back in the overworld, the chest wore " + back + " instead of the mark sent there");

			// A look and a mark at one place are two mods' doing, and neither takes off the other's.
			server.runOnServer(s -> PandoricalApi.chestOverlays().add(connection.getServerPlayer(), LOOK, List.of(chest, chest.above())));
			context.waitFor(client -> LOOK.equals(ChestOverlayStore.look(chest)));
			check(OVERWORLD_MARK.equals(context.computeOnClient(client -> ChestOverlayStore.get(chest))), "a look took a chest's mark off");
			server.runOnServer(s -> PandoricalApi.chestOverlays().replace(connection.getServerPlayer(), LOOK, List.of(chest)));
			context.waitFor(client -> ChestOverlayStore.look(chest.above()) == null);
			check(LOOK.equals(context.computeOnClient(client -> ChestOverlayStore.look(chest))), "replacing a look's places lost one still among them");
			server.runOnServer(s -> PandoricalApi.chestOverlays().replace(connection.getServerPlayer(), OVERWORLD_MARK, List.of()));
			context.waitFor(client -> ChestOverlayStore.get(chest) == null);
			check(LOOK.equals(context.computeOnClient(client -> ChestOverlayStore.look(chest))), "clearing a mark took a look off");
			server.runOnServer(s -> PandoricalApi.chestOverlays().remove(connection.getServerPlayer(), List.of(chest)));
			context.waitFor(client -> ChestOverlayStore.look(chest) == null);
		}
	}

	private static void check(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}
}
