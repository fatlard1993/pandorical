package justfatlard.pandorical.gametest;

import java.util.function.BooleanSupplier;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.npc.Npc;
import justfatlard.pandorical.npc.Task;
import justfatlard.pandorical.program.Program;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * Speed and Haste do for an NPC what they do for a player: one walks the same floor and breaks the same
 * block without them and then under each at its second level, 1.4 times as fast.
 */
public final class NpcsFeelPowers implements FabricClientGameTest {
	private static final int WAY = 24;

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, "pandorical", session -> {
			BlockPos[] where = new BlockPos[1];
			Npc[] made = new Npc[1];
			session.onServer(server -> {
				BlockPos corner = session.player().blockPosition().above(70);
				where[0] = corner;
				ServerLevel level = (ServerLevel) session.player().level();
				for (int x = -1; x <= WAY + 1; x++) for (int z = -1; z <= 1; z++) {
					level.setBlockAndUpdate(corner.offset(x, 0, z), Blocks.STONE.defaultBlockState());
					for (int y = 1; y <= 3; y++) level.setBlockAndUpdate(corner.offset(x, y, z), Blocks.AIR.defaultBlockState());
				}
				made[0] = PandoricalApi.npcs().create(level, Vec3.atBottomCenterOf(corner.above()), 0F, "quickened", null);
			});
			Npc npc = made[0];
			BlockPos corner = where[0];

			long strolled = walk(session, npc, corner, null);
			long hurried = walk(session, npc, corner, MobEffects.SPEED);
			within("the walk under Speed II", (double) hurried / strolled, 0.66, 0.78);

			long worked = breakIron(session, npc, corner, null);
			long hasted = breakIron(session, npc, corner, MobEffects.HASTE);
			within("the breaking under Haste II", (double) hasted / worked, 0.66, 0.82);
			session.onServer(server -> npc.discard());
		});
	}

	private static long walk(Smoke.Session session, Npc npc, BlockPos corner, Holder<MobEffect> power) {
		session.onServer(server -> {
			npc.teleportTo(corner.getX() + 0.5, corner.getY() + 1, corner.getZ() + 0.5);
			under(npc, power);
			npc.now(Task.walk(corner.offset(WAY, 1, 0)));
		});
		return until(session, npc, "walked there", () -> npc.getX() > corner.getX() + WAY - 1);
	}

	private static long breakIron(Smoke.Session session, Npc npc, BlockPos corner, Holder<MobEffect> power) {
		BlockPos iron = corner.offset(WAY / 2 + 1, 1, 0);
		session.onServer(server -> {
			npc.level().setBlockAndUpdate(iron, Blocks.IRON_BLOCK.defaultBlockState());
			npc.now(Task.call(one -> {}));
			npc.teleportTo(iron.getX() - 0.5, iron.getY(), iron.getZ() + 0.5);
			under(npc, power);
			Program.Parsed parsed = npc.runProgram("break nearest iron_block");
			if (parsed.program() == null) throw new AssertionError("the program was not taken: " + parsed);
		});
		long took = until(session, npc, "broken the iron", () -> npc.level().getBlockState(iron).isAir());
		session.onServer(server -> npc.runProgram((Program) null));
		return took;
	}

	private static void under(Npc npc, Holder<MobEffect> power) {
		npc.removeAllEffects();
		if (power != null) npc.addEffect(new MobEffectInstance(power, 2400, 1));
	}

	private static long until(Smoke.Session session, Npc npc, String what, BooleanSupplier done) {
		long[] began = {-1};
		boolean[] is = {false};
		for (int i = 0; i < 1200; i++) {
			session.onServer(server -> {
				if (began[0] < 0) began[0] = npc.level().getGameTime();
				is[0] = done.getAsBoolean();
				if (is[0]) began[0] = npc.level().getGameTime() - began[0];
			});
			if (is[0]) return began[0];
			session.waitTicks(1);
		}
		throw new AssertionError("the NPC never got it " + what + ": " + npc.getProgramFailure());
	}

	private static void within(String what, double share, double least, double most) {
		justfatlard.pandorical.Pandorical.LOGGER.info("[NpcsFeelPowers] {} took {} of the time", what, share);
		if (share < least || share > most) throw new AssertionError(what + " took " + share + " of the time, not " + least + " to " + most);
	}
}
