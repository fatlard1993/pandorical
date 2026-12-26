package justfatlard.pandorical.gametest;

import justfatlard.pandorical.api.BlockEntry;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.RelPos;
import justfatlard.pandorical.api.StructurePose;
import justfatlard.pandorical.client.structure.StructureManager;
import justfatlard.pandorical.structure.StructureRegistry;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.Arrays;
import java.util.List;
import java.util.function.IntConsumer;

/**
 * Structures that are only to look at cost nothing to whoever asks about decks, ladders or what
 * hangs on an entity, however many there are; and what can be stood on is still found among them,
 * through being replaced, let go, and everything on an anchor being sent again.
 */
public final class ManyStructures implements FabricClientGameTest {
	private static final int MANY = 3000;
	private static final String SHIP = "pandorical-gametest:many-ship", FLAG = "pandorical-gametest:many-flag";

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		Smoke.run(context, "pandorical", session -> {
			Entity[] anchor = new Entity[1], climber = new Entity[1];
			long[] alone = new long[2];
			session.onServer(server -> {
				ServerLevel level = server.overworld();
				Vec3 at = session.player().position().add(0, 6, 0);
				anchor[0] = stand(level, at);
				climber[0] = stand(level, at.add(0.5, 0.2, 0.5));
				PandoricalApi.structures().spawn(anchor[0], SHIP, List.of(ladder()), pose(at));
				PandoricalApi.structures().spawn(anchor[0], FLAG, List.of(ladder()), pose(at));
				check(!climbs(climber[0]), "a structure nobody made walkable can be climbed");
				PandoricalApi.structures().setWalkable(SHIP, true);
				check(climbs(climber[0]), "a walkable structure's ladder cannot be climbed");
				alone[0] = time(i -> climbs(climber[0]));
				alone[1] = time(i -> StructureRegistry.INSTANCE.handleStopTracking(climber[0], session.player()));
				for (int i = 0; i < MANY; i++) {
					Display.BlockDisplay unseen = new Display.BlockDisplay(EntityTypes.BLOCK_DISPLAY, level);
					unseen.setPos(at.add(200, 0, 0));
					PandoricalApi.structures().spawn(unseen, "pandorical-gametest:many" + i, List.of(ladder()), pose(at.add(200, 0, 0)));
				}
				long climb = time(i -> climbs(climber[0])), track = time(i -> StructureRegistry.INSTANCE.handleStopTracking(climber[0], session.player()));
				System.out.println("[many structures] a climb " + alone[0] + " ns alone, " + climb + " ns among " + MANY + "; tracking " + alone[1] + " ns, then " + track + " ns");
				check(climb < 20 * alone[0] + 1000, "asking for a ladder takes " + climb + " ns among " + MANY + " structures, " + alone[0] + " without them");
				check(track < 20 * alone[1] + 1000, "an entity coming into view takes " + track + " ns among " + MANY + " structures, " + alone[1] + " without them");
				check(climbs(climber[0]), "the ladder is lost among other structures");
			});
			session.waitTicks(10);
			known(context, true, true, "once spawned");
			session.onServer(server -> StructureRegistry.INSTANCE.handleStopTracking(anchor[0], session.player()));
			session.waitTicks(10);
			known(context, false, false, "once its anchor is out of view");
			session.onServer(server -> StructureRegistry.INSTANCE.handleStartTracking(anchor[0], session.player()));
			session.waitTicks(10);
			known(context, true, true, "once its anchor is back in view");
			session.onServer(server -> {
				PandoricalApi.structures().spawn(anchor[0], SHIP, List.of(ladder()), pose(anchor[0].position()));
				check(!climbs(climber[0]), "a walkable structure replaced by a plain one can still be climbed");
				PandoricalApi.structures().setWalkable(SHIP, true);
				check(climbs(climber[0]), "a structure spawned again and made walkable cannot be climbed");
				PandoricalApi.structures().despawn(SHIP);
				check(!climbs(climber[0]), "a structure let go can still be climbed");
				StructureRegistry.INSTANCE.handleStopTracking(anchor[0], session.player());
				StructureRegistry.INSTANCE.handleStartTracking(anchor[0], session.player());
			});
			session.waitTicks(10);
			known(context, false, true, "once the ship is let go");
			session.onServer(server -> {
				for (int i = 0; i < MANY; i++) PandoricalApi.structures().despawn("pandorical-gametest:many" + i);
				PandoricalApi.structures().despawn(FLAG);
				anchor[0].discard();
				climber[0].discard();
			});
			System.out.println("[pandorical test] PASSED ManyStructures");
		});
	}

	private static void known(ClientGameTestContext context, boolean ship, boolean flag, String when) {
		boolean[] has = context.computeOnClient(client -> new boolean[] {StructureManager.byId().containsKey(SHIP), StructureManager.byId().containsKey(FLAG)});
		check(has[0] == ship && has[1] == flag, "the client has the ship " + has[0] + " and the flag " + has[1] + " " + when + ", not " + ship + " and " + flag);
	}

	private static boolean climbs(Entity entity) {
		return StructureRegistry.INSTANCE.climbableAt(entity);
	}

	private static BlockEntry ladder() {
		return new BlockEntry(new RelPos(0, 0, 0), Blocks.LADDER.defaultBlockState());
	}

	private static StructurePose pose(Vec3 at) {
		return new StructurePose(at.x, at.y, at.z, 0);
	}

	private static ArmorStand stand(ServerLevel level, Vec3 at) {
		ArmorStand stand = new ArmorStand(EntityTypes.ARMOR_STAND, level);
		stand.setPos(at);
		stand.setNoGravity(true);
		level.addFreshEntity(stand);
		return stand;
	}

	/** Nanoseconds a call, the middle of several goes, so one pause of the machine's does not count. */
	private static long time(IntConsumer call) {
		long[] goes = new long[9];
		for (int go = 0; go < goes.length; go++) {
			long from = System.nanoTime();
			for (int i = 0; i < 400; i++) call.accept(i);
			goes[go] = (System.nanoTime() - from) / 400;
		}
		Arrays.sort(goes);
		return goes[goes.length / 2];
	}

	private static void check(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}
}
