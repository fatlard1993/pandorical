package justfatlard.pandorical.sleep;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import justfatlard.pandorical.Pandorical;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.entity.TickingBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.timeline.Timelines;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The rest of the world keeps pace with a night sped up by sleeping: crops grow, furnaces smelt,
 * snow settles and ice forms, storms strike, and, if an op wants, animals and monsters live through
 * the hours too, so a night slept through ends where a night waited out would have. Each is one of
 * an op's choices, kept in {@link SleepSpeed}'s saved data.
 *
 * <p>The clock already runs faster by its rate; each server tick here the level gets the extra
 * ticks of that rate's worth of the world, a fraction carried to the next tick so a rate of 2.5
 * gets three extra ticks every two. Only what ticks near players is sped, as vanilla ticks it.
 *
 * <p>All of it shares {@link #BUDGET_NANOS} of each server tick; what does not fit is dropped, not
 * owed. A server that ran over its fifty milliseconds would drop whole ticks of its own, and each
 * one dropped at a fast clock sends every client's sun back by the clock's rate in ticks.
 */
public final class SleepWorld {
	private SleepWorld() {}

	/** One of an op's choices about the sped-up night, stored as text by key. */
	public record Choice<T>(String key, T fallback) {}

	public static final Choice<Boolean> WAIT_FOR_PERCENTAGE = new Choice<>("wait_for_percentage", false);
	/** In hundredths: how much a few sleepers count toward the fastest speed. */
	public static final Choice<Integer> PULL = new Choice<>("pull", 50);
	public static final Choice<Boolean> MESSAGES = new Choice<>("messages", true);
	public static final Choice<Boolean> RANDOM_TICKS = new Choice<>("random_ticks", true);
	public static final Choice<Boolean> BLOCK_ENTITIES = new Choice<>("block_entities", false);
	public static final Choice<Boolean> SNOW = new Choice<>("snow", true);
	public static final Choice<Boolean> ICE = new Choice<>("ice", true);
	public static final Choice<Boolean> LIGHTNING = new Choice<>("lightning", true);
	public static final Choice<Boolean> GAME_TIME = new Choice<>("game_time", false);
	public static final Choice<Boolean> ANIMALS = new Choice<>("animals", false);
	public static final Choice<Boolean> MONSTERS = new Choice<>("monsters", false);
	/** In percent of the clock's extra ticks. */
	public static final Choice<Integer> ANIMAL_PACE = new Choice<>("animal_pace", 25);
	public static final Choice<Integer> MONSTER_PACE = new Choice<>("monster_pace", 25);

	/** A sped night is a few hundred extra ticks at most; past this a server is being asked to fall over. */
	private static final int MOST_EXTRA_TICKS = 100;
	private static final int MESSAGE_EVERY = 10;
	/** How much of a server tick's fifty milliseconds the sped night may take, across every level. */
	private static final long BUDGET_NANOS = 20_000_000L;

	/** The time, in nanoseconds: the system's, or a stand-in a test hands it. */
	public static java.util.function.LongSupplier clock = System::nanoTime;

	/** When this server tick's share of sped-night work runs out. */
	private static long deadline;

	/** The start of a server tick's sped-night work: the budget is the whole tick's, not each level's. */
	public static void startTick() {
		deadline = clock.getAsLong() + BUDGET_NANOS;
	}

	private static boolean outOfTime() {
		return clock.getAsLong() - deadline > 0;
	}

	/** Per level: the fraction of an extra tick, and of a mob tick, carried to the next server tick. */
	private static final class Carry {
		double world;
		double animals;
		double monsters;
	}

	private static final Map<ResourceKey<Level>, Carry> carried = new HashMap<>();

	public static boolean on(MinecraftServer server, Choice<Boolean> choice) {
		String stored = SleepSpeed.Choices.get(server).more.get(choice.key());
		return stored != null ? Boolean.parseBoolean(stored) : choice.fallback();
	}

	public static int amount(MinecraftServer server, Choice<Integer> choice) {
		String stored = SleepSpeed.Choices.get(server).more.get(choice.key());
		try {
			return stored != null ? Integer.parseInt(stored) : choice.fallback();
		} catch (NumberFormatException e) {
			return choice.fallback();
		}
	}

	public static <T> void choose(MinecraftServer server, Choice<T> choice, T value) {
		SleepSpeed.Choices choices = SleepSpeed.Choices.get(server);
		choices.more.put(choice.key(), String.valueOf(value));
		choices.setDirty();
	}

	static double pull(MinecraftServer server) {
		return Math.clamp(amount(server, PULL), 5, 100) / 100.0;
	}

	/** How many must be asleep before the night speeds up: one, unless the sleeping percentage is waited for. */
	static int needed(ServerLevel level, int players) {
		if (!on(level.getServer(), WAIT_FOR_PERCENTAGE)) return 1;
		int percent = level.getGameRules().get(GameRules.PLAYERS_SLEEPING_PERCENTAGE);
		return Math.max(1, Mth.ceil(players * percent / 100.0F));
	}

	/** One server tick of a level whose clock runs at {@code rate}. */
	public static void tick(ServerLevel level, float rate) {
		MinecraftServer server = level.getServer();
		if (!SleepSpeed.replacesSkip(level)) {
			carried.remove(level.dimension());
			return;
		}
		if (on(server, MESSAGES) && server.getTickCount() % MESSAGE_EVERY == 0) tellSleepers(level, rate);
		if (rate <= 1.0F) {
			carried.remove(level.dimension());
			return;
		}

		Carry carry = carried.computeIfAbsent(level.dimension(), key -> new Carry());
		carry.world += rate - 1.0F;
		int extra = Math.min(MOST_EXTRA_TICKS, (int) carry.world);
		carry.world -= (int) carry.world;
		if (extra == 0) return;

		simulate(level, extra);

		carry.animals += extra * amount(server, ANIMAL_PACE) / 100.0;
		carry.monsters += extra * amount(server, MONSTER_PACE) / 100.0;
		int animalTicks = on(server, ANIMALS) ? Math.min(MOST_EXTRA_TICKS, (int) carry.animals) : 0;
		int monsterTicks = on(server, MONSTERS) ? Math.min(MOST_EXTRA_TICKS, (int) carry.monsters) : 0;
		carry.animals -= (int) carry.animals;
		carry.monsters -= (int) carry.monsters;
		if (animalTicks > 0 || monsterTicks > 0) tickMobs(level, animalTicks, monsterTicks);
	}

	/** Up to {@code extra} ticks of the world beyond the clock's own; how many were done. */
	public static int simulate(ServerLevel level, int extra) {
		MinecraftServer server = level.getServer();
		boolean randomTicks = on(server, RANDOM_TICKS);
		boolean snow = on(server, SNOW);
		boolean ice = on(server, ICE);
		boolean lightning = on(server, LIGHTNING);
		boolean blockEntities = on(server, BLOCK_ENTITIES);
		boolean gameTime = on(server, GAME_TIME);
		int tickSpeed = level.getGameRules().get(GameRules.RANDOM_TICK_SPEED);

		List<LevelChunk> chunks = new ArrayList<>();
		level.getChunkSource().chunkMap.forEachBlockTickingChunk(chunks::add);
		RandomSource random = level.getRandom();

		int tick = 0;
		for (; tick < extra && !outOfTime(); tick++) {
			if (gameTime) level.tickTime();
			for (LevelChunk chunk : chunks) {
				if (randomTicks) randomTicks(level, chunk, tickSpeed, random);
				if (snow || ice) {
					for (int i = 0; i < tickSpeed; i++) {
						if (random.nextInt(48) == 0) {
							BlockPos spot = level.getBlockRandomPos(chunk.getPos().getMinBlockX(), 0, chunk.getPos().getMinBlockZ(), 15);
							precipitation(level, spot, snow, ice);
						}
					}
				}
				if (lightning) level.tickThunder(chunk);
			}
			if (blockEntities) {
				// A ticker can place a block entity, which vanilla adds to this list straight away
				// outside its own pass: walked from a copy.
				for (TickingBlockEntity ticker : List.copyOf(level.blockEntityTickers)) {
					if (!ticker.isRemoved() && level.shouldTickBlocksAt(ticker.getPos())) ticker.tick();
				}
			}
		}
		return tick;
	}

	/** Vanilla's random ticks for one chunk, without the ice and snow pass it folds in. */
	private static void randomTicks(ServerLevel level, LevelChunk chunk, int tickSpeed, RandomSource random) {
		if (tickSpeed <= 0) return;
		int minX = chunk.getPos().getMinBlockX();
		int minZ = chunk.getPos().getMinBlockZ();
		LevelChunkSection[] sections = chunk.getSections();
		for (int index = 0; index < sections.length; index++) {
			LevelChunkSection section = sections[index];
			if (!section.isRandomlyTicking()) continue;
			int minY = SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(index));
			for (int i = 0; i < tickSpeed; i++) {
				BlockPos pos = level.getBlockRandomPos(minX, minY, minZ, 15);
				BlockState state = section.getBlockState(pos.getX() - minX, pos.getY() - minY, pos.getZ() - minZ);
				if (state.isRandomlyTicking()) state.randomTick(level, pos, random);
				FluidState fluid = state.getFluidState();
				if (fluid.isRandomlyTicking()) fluid.randomTick(level, pos, random);
			}
		}
	}

	/** Vanilla's ice and snow pass for one spot, each half only when an op wants it. */
	private static void precipitation(ServerLevel level, BlockPos pos, boolean snow, boolean ice) {
		BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, pos);
		BlockPos below = top.below();
		Biome biome = level.getBiome(top).value();
		if (ice && biome.shouldFreeze(level, below)) level.setBlockAndUpdate(below, Blocks.ICE.defaultBlockState());
		if (!level.isRaining()) return;
		if (snow) {
			int most = level.getGameRules().get(GameRules.MAX_SNOW_ACCUMULATION_HEIGHT);
			if (most > 0 && biome.shouldSnow(level, top)) {
				BlockState state = level.getBlockState(top);
				if (state.is(Blocks.SNOW)) {
					int layers = state.getValue(SnowLayerBlock.LAYERS);
					if (layers < Math.min(most, 8)) {
						BlockState more = state.setValue(SnowLayerBlock.LAYERS, layers + 1);
						Block.pushEntitiesUp(state, more, level, top);
						level.setBlockAndUpdate(top, more);
					}
				} else {
					level.setBlockAndUpdate(top, Blocks.SNOW.defaultBlockState());
				}
			}
		}
		Biome.Precipitation falling = biome.getPrecipitationAt(below, level.getSeaLevel());
		if (falling != Biome.Precipitation.NONE) {
			BlockState state = level.getBlockState(below);
			state.getBlock().handlePrecipitation(state, level, below, falling);
		}
	}

	/** Extra ticks for the animals and monsters that are ticking now, riders with what they ride. */
	private static void tickMobs(ServerLevel level, int animalTicks, int monsterTicks) {
		List<Entity> animals = new ArrayList<>();
		List<Entity> monsters = new ArrayList<>();
		for (Entity entity : level.getAllEntities()) {
			if (entity.isRemoved() || entity.isPassenger()) continue;
			if (entity instanceof Animal) animals.add(entity);
			else if (entity instanceof Enemy) monsters.add(entity);
		}
		tickAll(level, animals, animalTicks);
		tickAll(level, monsters, monsterTicks);
	}

	private static void tickAll(ServerLevel level, List<Entity> entities, int ticks) {
		for (int tick = 0; tick < ticks && !outOfTime(); tick++) {
			for (Entity entity : entities) {
				if (!entity.isRemoved() && !entity.isPassenger() && level.isPositionEntityTicking(entity.blockPosition())) {
					level.tickNonPassenger(entity);
				}
			}
		}
	}

	/**
	 * In each player's action bar: how many are asleep, and how long till dawn or how many more are
	 * needed. Asleep here is in bed, counted the moment they lie down, though the night only speeds up
	 * for them once they have lain there the few seconds vanilla wants before skipping one.
	 */
	private static void tellSleepers(ServerLevel level, float rate) {
		int players = SleepSpeed.playersIn(level);
		int inBed = 0;
		for (ServerPlayer player : level.players()) {
			if (!player.isSpectator() && player.isSleeping()) inBed++;
		}
		if (inBed == 0) return;
		int asleep = inBed + justfatlard.pandorical.dream.Dreams.dreamersFrom(level);

		Component message;
		int needed = needed(level, players);
		String tally = players > 1 ? asleep + " of " + players + " asleep" : "";
		if (asleep < needed) {
			int more = needed - asleep;
			message = Component.literal("⌛ " + (tally.isEmpty() ? "" : tally + ", ") + more + " more needed").withStyle(ChatFormatting.RED);
		} else if (rate > 1.0F) {
			long left = ticksToDawn(level);
			if (left <= 0) return;
			long seconds = Math.max(1, Math.round(left / (rate * 20.0)));
			message = Component.literal("⌛ " + (tally.isEmpty() ? "" : tally + ", ") + "dawn in " + seconds + "s").withStyle(ChatFormatting.GOLD);
		} else if (!tally.isEmpty()) {
			message = Component.literal("⌛ " + tally).withStyle(ChatFormatting.GOLD);
		} else {
			return;
		}
		for (ServerPlayer player : level.players()) player.sendSystemMessage(message, true);
	}

	private static long ticksToDawn(ServerLevel level) {
		return level.registryAccess().get(Timelines.OVERWORLD_DAY)
			.flatMap(day -> day.value().periodTicks())
			.map(period -> period - level.getDefaultClockTime() % period)
			.orElse(0L);
	}

	/**
	 * A server moving over from SleepWarp keeps its night: SleepWarp's config, where one is found, is
	 * read into a world's choices once, the first time this world starts without them, and the
	 * speed-up is turned on, since SleepWarp being installed meant it was.
	 */
	public static void takeSleepWarpSettings(MinecraftServer server) {
		if (server.overworld() == null) return;
		SleepSpeed.Choices choices = SleepSpeed.Choices.get(server);
		if (choices.more.containsKey("taken")) return;
		Path config = FabricLoader.getInstance().getConfigDir();
		Path file = null;
		for (String name : new String[] {"sleepwarp.json", "sleepwarp-server.json", "sleepwarp-client.json"}) {
			if (Files.exists(config.resolve(name))) {
				file = config.resolve(name);
				break;
			}
		}
		if (file == null) return;
		try (Reader reader = Files.newBufferedReader(file)) {
			JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
			if (choices.enabled == null) choices.enabled = true;
			JsonElement fastest = json.get("max_ticks_added");
			if (fastest != null && fastest.isJsonPrimitive() && choices.fastest == null) {
				choices.fastest = Math.clamp(fastest.getAsInt() + 1, 2, SleepSpeed.MOST_FASTEST);
			}
			take(json, "use_sleep_percentage", WAIT_FOR_PERCENTAGE, choices);
			take(json, "action_bar_messages", MESSAGES, choices);
			take(json, "tick_random_block", RANDOM_TICKS, choices);
			take(json, "tick_block_entities", BLOCK_ENTITIES, choices);
			take(json, "tick_snow_accumulation", SNOW, choices);
			take(json, "tick_ice_freezing", ICE, choices);
			take(json, "tick_lightning", LIGHTNING, choices);
			take(json, "tick_game_time", GAME_TIME, choices);
			take(json, "tick_animals", ANIMALS, choices);
			take(json, "tick_monsters", MONSTERS, choices);
			hundredths(json, "player_multiplier", PULL, 5, 100, choices);
			hundredths(json, "animal_tick_multiplier", ANIMAL_PACE, 0, 200, choices);
			hundredths(json, "monster_tick_multiplier", MONSTER_PACE, 0, 200, choices);
			Pandorical.LOGGER.info("[pandorical] sleeping took SleepWarp's settings from {}", file.getFileName());
		} catch (IOException | RuntimeException e) {
			Pandorical.LOGGER.warn("[pandorical] could not read {}; sleeping keeps its own settings", file.getFileName(), e);
		}
		choices.more.put("taken", "true");
		choices.setDirty();
	}

	private static void take(JsonObject json, String name, Choice<Boolean> choice, SleepSpeed.Choices choices) {
		JsonElement value = json.get(name);
		if (value != null && value.isJsonPrimitive() && !choices.more.containsKey(choice.key())) {
			choices.more.put(choice.key(), String.valueOf(value.getAsBoolean()));
		}
	}

	private static void hundredths(JsonObject json, String name, Choice<Integer> choice, int least, int most, SleepSpeed.Choices choices) {
		JsonElement value = json.get(name);
		if (value != null && value.isJsonPrimitive() && !choices.more.containsKey(choice.key())) {
			choices.more.put(choice.key(), String.valueOf(Math.clamp((int) Math.round(value.getAsDouble() * 100), least, most)));
		}
	}
}
