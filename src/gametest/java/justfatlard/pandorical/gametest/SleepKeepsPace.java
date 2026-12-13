package justfatlard.pandorical.gametest;

import justfatlard.pandorical.drops.DropsPolicy;
import justfatlard.pandorical.sleep.SleepSpeed;
import justfatlard.pandorical.sleep.SleepWorld;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * A night sped up by sleeping grows crops with it, and a server that ran SleepWarp or Get It
 * Together, Drops! keeps what it had set in them.
 */
public final class SleepKeepsPace implements FabricClientGameTest {

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, "pandorical", session -> {
			// SleepWarp's config, read once into the world's choices.
			Path sleepWarp = FabricLoader.getInstance().getConfigDir().resolve("sleepwarp.json");
			write(sleepWarp, "{\"max_ticks_added\": 60, \"player_multiplier\": 0.8, \"use_sleep_percentage\": true, \"tick_animals\": true, \"animal_tick_multiplier\": 0.5}");
			AtomicReference<String> took = new AtomicReference<>();
			try {
				session.onServer(server -> {
					SleepWorld.takeSleepWarpSettings(server);
					took.set(SleepSpeed.enabled(server) + " " + SleepSpeed.fastest(server) + " "
						+ SleepWorld.amount(server, SleepWorld.PULL) + " " + SleepWorld.on(server, SleepWorld.WAIT_FOR_PERCENTAGE) + " "
						+ SleepWorld.on(server, SleepWorld.ANIMALS) + " " + SleepWorld.amount(server, SleepWorld.ANIMAL_PACE));
				});
			} finally {
				delete(sleepWarp);
			}
			check("true 61 80 true true 50".equals(took.get()), "SleepWarp's settings came over as " + took.get());

			// Get It Together, Drops!'s copy in the world, read once too.
			AtomicReference<String> merged = new AtomicReference<>();
			session.onServer(server -> {
				Path toml = server.getWorldPath(LevelResource.ROOT).resolve("serverconfig").resolve("getittogetherdrops-server.toml");
				write(toml, "#The radius\nradius = 2.0\ncheckY = true\n");
				DropsPolicy.takeGetItTogetherSettings(server);
				merged.set(DropsPolicy.mergeRadius(server) + " " + DropsPolicy.verticalTenths(server));
			});
			check("20 20".equals(merged.get()), "Get It Together's settings came over as " + merged.get());

			// Crops grow through a sped night: a random tick on every block each extra tick, so a
			// planted crop cannot help but grow in a few hundred of them.
			AtomicInteger age = new AtomicInteger(-1);
			session.onServer(server -> {
				ServerLevel level = session.player().level();
				BlockPos at = session.player().blockPosition().offset(3, 0, 0);
				level.setBlockAndUpdate(at.below(), Blocks.FARMLAND.defaultBlockState());
				level.setBlockAndUpdate(at, Blocks.WHEAT.defaultBlockState());
				level.setBlockAndUpdate(at.above(), Blocks.AIR.defaultBlockState());
				int ticks = level.getGameRules().get(GameRules.RANDOM_TICK_SPEED);
				level.getGameRules().set(GameRules.RANDOM_TICK_SPEED, 4096, server);
				SleepSpeed.choose(server, true);
				// A stopped clock: four hundred ticks at this tick speed is far past a server tick's
				// budget, and what is checked here is that they grow crops, not how many fit
				SleepWorld.clock = () -> 0L;
				try {
					for (int i = 0; i < 10; i++) {
						SleepWorld.startTick();
						SleepWorld.tick(level, 41);
					}
				} finally {
					SleepWorld.clock = System::nanoTime;
				}
				level.getGameRules().set(GameRules.RANDOM_TICK_SPEED, ticks, server);
				SleepSpeed.choose(server, false);
				age.set(level.getBlockState(at).getValue(CropBlock.AGE));
			});
			check(age.get() > 0, "wheat did not grow through four hundred sped-up ticks: age " + age.get());
			System.out.println("[pandorical-test] sleep keeps pace passed");
		});
	}

	private static void write(Path file, String text) {
		try {
			Files.createDirectories(file.getParent());
			Files.writeString(file, text);
		} catch (IOException e) {
			throw new AssertionError("could not write " + file, e);
		}
	}

	private static void delete(Path file) {
		try {
			Files.deleteIfExists(file);
		} catch (IOException ignored) {
		}
	}

	private static void check(boolean ok, String complaint) {
		if (!ok) throw new AssertionError(complaint);
	}
}
