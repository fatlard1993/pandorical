package justfatlard.pandorical.sleep;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.clock.WorldClock;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Sleeping speeds the night up instead of skipping it: while players sleep, their dimension's clock runs
 * faster, the more of them asleep the faster, up to the speed an op sets, and it runs at its own speed
 * again once nobody is asleep. The clock's rate travels to clients with its time, so the sky turns
 * smoothly on any client, vanilla's included. Off until an op turns it on. What else runs faster
 * with the clock, the countdown in the action bar and the wait for the sleeping percentage are
 * {@link SleepWorld}'s.
 *
 * <p>A thunderstorm is still slept through the vanilla way, which skips to morning and clears it.
 */
public final class SleepSpeed {
	private SleepSpeed() {}

	public static final int DEFAULT_FASTEST = 40;
	public static final int MOST_FASTEST = 100;
	/** A rate this close to the wanted one is left, so a clock is not re-sent every tick. */
	private static final float CLOSE_ENOUGH = 0.05F;

	public static void register() {
		ServerLifecycleEvents.SERVER_STARTED.register(SleepSpeed::restoreLeftOver);
		ServerLifecycleEvents.SERVER_STARTED.register(SleepWorld::takeSleepWarpSettings);
		ServerLifecycleEvents.SERVER_STOPPING.register(SleepSpeed::restoreLeftOver);
		ServerTickEvents.END_SERVER_TICK.register(SleepSpeed::tick);
	}

	public static boolean enabled(MinecraftServer server) {
		Boolean chosen = Choices.get(server).enabled;
		return chosen != null && chosen;
	}

	public static int fastest(MinecraftServer server) {
		Integer chosen = Choices.get(server).fastest;
		return chosen != null ? chosen : DEFAULT_FASTEST;
	}

	public static void choose(MinecraftServer server, boolean on) {
		Choices choices = Choices.get(server);
		choices.enabled = on;
		choices.setDirty();
	}

	public static void chooseFastest(MinecraftServer server, int fastest) {
		Choices choices = Choices.get(server);
		choices.fastest = Math.clamp(fastest, 2, MOST_FASTEST);
		choices.setDirty();
	}

	/** For the level's tick: whether its night is sped up rather than skipped once enough players sleep. */
	public static boolean replacesSkip(ServerLevel level) {
		return enabled(level.getServer()) && !level.isThundering() && level.dimensionType().defaultClock().isPresent();
	}

	/**
	 * How fast a level's clock should run now: 1 when nobody there is asleep, or too few for the
	 * sleeping percentage when an op wants it waited for.
	 *
	 * <p>Between one sleeper and everyone, the share asleep is bent by how much an op wants a few
	 * sleepers to count: at one half it is the share itself, above it a few sleepers speed the night
	 * nearly as much as all of them, below it they barely do. Everyone asleep is always the fastest.
	 */
	static float wantedRate(ServerLevel level, int fastest) {
		if (!replacesSkip(level)) return 1.0F;
		int players = playersIn(level), asleep = asleepIn(level);
		if (asleep == 0 || asleep < SleepWorld.needed(level, players)) return 1.0F;
		double share = asleep / (double) players;
		double pull = SleepWorld.pull(level.getServer());
		double bent = share * pull / (2 * share * pull - pull - share + 1);
		return (float) (1.0 + (fastest - 1) * bent);
	}

	/** Its dreamers among them, though they are in their dream's world. */
	static int playersIn(ServerLevel level) {
		int players = justfatlard.pandorical.dream.Dreams.dreamersFrom(level);
		for (ServerPlayer player : level.players()) {
			if (!player.isSpectator()) players++;
		}
		return players;
	}

	/** A dreamer is asleep in the level they lay down in, for that one night. */
	static int asleepIn(ServerLevel level) {
		int asleep = justfatlard.pandorical.dream.Dreams.dreamersFrom(level);
		for (ServerPlayer player : level.players()) {
			if (!player.isSpectator() && player.isSleepingLongEnough()) asleep++;
		}
		return asleep;
	}

	private static void tick(MinecraftServer server) {
		Choices choices = Choices.get(server);
		// Nothing to speed up and nothing of ours to put back: every clock would be wanted at its
		// own speed and left alone, so the levels need not be walked at all
		if (choices.sped.isEmpty() && !(Boolean.TRUE.equals(choices.enabled) && anyoneAsleep(server))) return;
		int fastest = fastest(server);
		// One clock may keep time for more than one level: it runs as fast as the fastest of them wants
		Map<Holder<WorldClock>, Float> wanted = new HashMap<>();
		for (ServerLevel level : server.getAllLevels()) {
			level.dimensionType().defaultClock().ifPresent(clock -> wanted.merge(clock, wantedRate(level, fastest), Math::max));
		}
		for (Map.Entry<Holder<WorldClock>, Float> entry : wanted.entrySet()) {
			Holder<WorldClock> clock = entry.getKey();
			String id = clock.unwrapKey().map(key -> key.identifier().toString()).orElse(null);
			if (id == null) continue;
			boolean ours = choices.sped.contains(id);
			float rate = entry.getValue();
			// A clock nobody here sped up is left as it is, whatever an op or another mod set it to
			if (!ours && rate <= 1.0F) continue;
			float now = server.clockManager().getInstance(clock).rate();
			if (Math.abs(now - rate) > CLOSE_ENOUGH) server.clockManager().setRate(clock, rate);
			if (rate > 1.0F && !ours) {
				choices.sped.add(id);
				choices.setDirty();
			} else if (rate <= 1.0F && ours) {
				choices.sped.remove(id);
				choices.setDirty();
			}
		}
		SleepWorld.startTick();
		for (ServerLevel level : server.getAllLevels()) {
			SleepWorld.tick(level, wantedRate(level, fastest));
		}
	}

	/**
	 * Whether any player anywhere is in bed: the only way a clock comes to be wanted faster, and the
	 * moment the sleepers are told their count, before the few seconds the speed-up waits for.
	 */
	private static boolean anyoneAsleep(MinecraftServer server) {
		if (justfatlard.pandorical.dream.Dreams.anyDreaming(server)) return true;
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!player.isSpectator() && player.isSleeping()) return true;
		}
		return false;
	}

	/**
	 * A clock's rate is kept with the world, so one sped up when the server stopped, or crashed, would
	 * stay fast through every day after. Put back at each start and each stop.
	 */
	public static void restoreLeftOver(MinecraftServer server) {
		// A server that failed to start still stops, with no world to read; throwing here would
		// skip every stop handler after this one
		if (server.overworld() == null) return;
		Choices choices = Choices.get(server);
		if (choices.sped.isEmpty()) return;
		var clocks = server.registryAccess().lookupOrThrow(Registries.WORLD_CLOCK);
		for (String id : List.copyOf(choices.sped)) {
			Identifier location = Identifier.tryParse(id);
			if (location != null) {
				clocks.get(ResourceKey.create(Registries.WORLD_CLOCK, location))
					.ifPresent(clock -> server.clockManager().setRate(clock, 1.0F));
			}
			choices.sped.remove(id);
		}
		choices.setDirty();
	}

	/** An op's choices about sleeping, and which clocks are running fast, kept with the world. */
	static final class Choices extends SavedData {
		private record Stored(Optional<Boolean> enabled, Optional<Integer> fastest, List<String> sped, Map<String, String> more) {
			static final Codec<Stored> CODEC = RecordCodecBuilder.create(instance -> instance.group(
				Codec.BOOL.optionalFieldOf("speeds_night").forGetter(Stored::enabled),
				Codec.INT.optionalFieldOf("fastest").forGetter(Stored::fastest),
				Codec.STRING.listOf().optionalFieldOf("sped_clocks", List.of()).forGetter(Stored::sped),
				Codec.unboundedMap(Codec.STRING, Codec.STRING).optionalFieldOf("more", Map.of()).forGetter(Stored::more)
			).apply(instance, Stored::new));
		}

		static final Codec<Choices> CODEC = Stored.CODEC.xmap(Choices::fromStored, Choices::toStored);
		private static final SavedDataType<Choices> TYPE = new SavedDataType<>(
			Identifier.fromNamespaceAndPath("pandorical", "sleep"), Choices::new, CODEC, DataFixTypes.LEVEL);

		Boolean enabled;
		Integer fastest;
		final Set<String> sped = new LinkedHashSet<>();
		/** SleepWorld's choices, by key, each absent until an op has chosen. */
		final Map<String, String> more = new HashMap<>();

		/** The running server's, held weakly: asked every tick. */
		private record Held(java.lang.ref.WeakReference<MinecraftServer> server, Choices choices) {}

		private static volatile Held held;

		static Choices get(MinecraftServer server) {
			Held now = held;
			if (now != null && now.server().get() == server) return now.choices();
			Choices choices = server.overworld().getDataStorage().computeIfAbsent(TYPE);
			held = new Held(new java.lang.ref.WeakReference<>(server), choices);
			return choices;
		}

		private static Choices fromStored(Stored stored) {
			Choices choices = new Choices();
			choices.enabled = stored.enabled().orElse(null);
			choices.fastest = stored.fastest().orElse(null);
			choices.sped.addAll(stored.sped());
			choices.more.putAll(stored.more());
			return choices;
		}

		private Stored toStored() {
			return new Stored(Optional.ofNullable(enabled), Optional.ofNullable(fastest), new ArrayList<>(sped), new HashMap<>(more));
		}
	}
}
