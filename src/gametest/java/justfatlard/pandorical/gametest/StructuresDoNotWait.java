package justfatlard.pandorical.gametest;

import java.util.List;
import justfatlard.pandorical.push.StructurePresence;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.structures.DesertPyramidPiece;
import net.minecraft.world.phys.Vec3;

/** Which structures are near is no reason for the server to stop and make the land they would be in. */
public final class StructuresDoNotWait implements FabricClientGameTest {

	private static final int UNMADE = 100_000;

	/** Which structures stand somewhere is settled early in the making of land: waiting that far is waiting too. */
	private static boolean begun(ServerLevel level, ChunkPos at) {
		try {
			var visible = ServerChunkCache.class.getDeclaredMethod("getVisibleChunkIfPresent", long.class);
			visible.setAccessible(true);
			ChunkStatus reached = ((ChunkHolder) visible.invoke(level.getChunkSource(), at.pack())).getLatestStatus();
			return reached != null && reached.isOrAfter(ChunkStatus.STRUCTURE_REFERENCES);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;

		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			world.getConnection().waitForChunksRender();
			world.getServer().runOnServer(server -> {
				ServerPlayer player = world.getConnection().getServerPlayer();
				ServerLevel level = player.level();
				Vec3 home = player.position();
				BlockPos far = player.blockPosition().offset(UNMADE, 0, 0);
				ChunkPos chunk = ChunkPos.containing(far);
				Object said;
				boolean waited;
				try {
					player.setPos(Vec3.atBottomCenterOf(far));
					level.getChunkSource().addTicketWithRadius(TicketType.PORTAL, chunk, 1);
					level.getChunkSource().tick(() -> false, false);
					check(level.hasChunkAt(far) && !begun(level, chunk), "the land is not on its way, so this shows nothing");
					said = StructurePresence.around(player);
					waited = begun(level, chunk);
				} finally {
					player.setPos(home);
					level.getChunkSource().removeTicketWithRadius(TicketType.PORTAL, chunk, 1);
				}
				check(!waited, "the server stopped for land that is on its way");
				check(said == null, "something is said of land that is not there");
				// Land that is there still says what stands on it.
				LevelChunk here = level.getChunkSource().getChunkNow(player.chunkPosition().x(), player.chunkPosition().z());
				var pyramid = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getOrThrow(BuiltinStructures.DESERT_PYRAMID).value();
				StructureStart start = new StructureStart(pyramid, here.getPos(), 0, new PiecesContainer(List.of(
					new DesertPyramidPiece(level.getRandom(), here.getPos().getMinBlockX(), here.getPos().getMinBlockZ()))));
				check(!StructurePresence.around(player).containsKey("approach:minecraft:desert_pyramid"), "a pyramid is near before there is one");
				here.setStartForStructure(pyramid, start);
				here.addReferenceForStructure(pyramid, here.getPos().pack());
				BlockPos middle = start.getBoundingBox().getCenter();
				player.setPos(Vec3.atCenterOf(middle));
				var inside = StructurePresence.around(player);
				player.setPos(home);
				check(inside.getOrDefault("structure:minecraft:desert_pyramid", 0F) == 1F && inside.getOrDefault("approach:minecraft:desert_pyramid", 0F) == 1F, "inside a pyramid a player is told " + inside);
			});
		}
		System.out.println("[pandorical test] PASSED StructuresDoNotWait");
	}

	private static void check(boolean ok, String complaint) {
		if (!ok) throw new AssertionError(complaint);
	}
}
