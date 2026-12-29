package justfatlard.pandorical.api;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Objects;
import java.util.function.BiFunction;
import java.util.function.Predicate;

/**
 * Dreams: a player who sleeps sometimes wakes somewhere else, their pack put aside, and comes back
 * to their bed with it, keeping only the dream's keepsakes. A mod registers its dream (a dimension,
 * where to land, what may come back) once at init; Pandorical rolls for it each night, takes the
 * player in, holds them there as a {@link VisitApi.Keeper}, and wakes them by any way out: the wake
 * key, {@code /wake}, a death, a fall, a teleport out, or {@link VisitApi#leave}.
 *
 * <p>Ops turn dreams on, set the odds and weigh each dream against the others on Pandorical's
 * settings page, under Dreams. A dreamer counts as asleep in the world they lay down in until
 * that night is over, so it passes for them as for anyone in a bed.
 *
 * <p>All of it runs on the server thread. New in 15.46, with realms and visits.
 */
public interface DreamApi {
	/** How a dream treats its dreamer. */
	record Rules(boolean wakeOnDeath, int wakeBelow, boolean nightVision, @Nullable GameType gameMode, boolean flight,
			boolean keepEffects) {
		/**
		 * Woken by a blow that would kill, and by a fall more than 8 blocks below the dream's floor;
		 * in survival, without flight, effects carried in and out as they are, and no night vision.
		 */
		public static final Rules DEFAULT = new Rules(true, 8, false, GameType.SURVIVAL, false, true);

		/** A death in the dream wakes them alive, as they lay down, instead of killing them there. */
		public Rules wakeOnDeath(boolean on) { return new Rules(on, wakeBelow, nightVision, gameMode, flight, keepEffects); }

		/** Woken this many blocks below the dream's lowest block. */
		public Rules wakeBelow(int blocks) { return new Rules(wakeOnDeath, blocks, nightVision, gameMode, flight, keepEffects); }

		/** Night vision for as long as the dream lasts, put back if anything takes it. */
		public Rules nightVision(boolean on) { return new Rules(wakeOnDeath, wakeBelow, on, gameMode, flight, keepEffects); }

		/** The game mode dreamed in; null leaves them in the one they lay down in. */
		public Rules gameMode(@Nullable GameType mode) { return new Rules(wakeOnDeath, wakeBelow, nightVision, mode, flight, keepEffects); }

		/** Whether the dreamer may fly. Flight granted in the waking world stays there either way. */
		public Rules flight(boolean on) { return new Rules(wakeOnDeath, wakeBelow, nightVision, gameMode, on, keepEffects); }

		/** True: effects running go in and come out as they are. False: put aside with the pack and handed back. */
		public Rules keepEffects(boolean on) { return new Rules(wakeOnDeath, wakeBelow, nightVision, gameMode, flight, on); }
	}

	/** Why a dreamer woke. */
	enum Waking {
		/** The wake key, or {@code /wake}. */
		PLAYER,
		/** A blow that would have killed them. */
		DIED,
		/** They fell below the dream's floor. */
		FELL,
		/** Out of the dream's world some other way (another mod's teleport), or the dream gone from under them. */
		LEFT,
		/** Somewhere they have to be that outranks the dream: {@link VisitApi#leave} with {@code OUTRANKED}. */
		OUTRANKED,
		/** {@link VisitApi#leave} with {@code WORLD_ENDED}. */
		WORLD_ENDED,
		/** An operator's doing, {@link VisitApi#leave} with {@code OPERATOR}. */
		OPERATOR
	}

	/** A dream's own part in its nights. Each is optional; one that throws is logged and skipped. */
	interface Hooks {
		Hooks NONE = new Hooks() {};

		/**
		 * The line said in chat when they arrive, and again when they come back to the server still
		 * dreaming. {@code said} is Pandorical's own; return it, or the dream's instead.
		 */
		default Component arrived(ServerPlayer player, boolean rejoined, Component said) {
			return said;
		}

		/**
		 * They woke, their pack back and {@code kept} (copies of the keepsakes that came with them)
		 * in it. Returns the line for the action bar, {@code said} being Pandorical's own for
		 * {@code why}; null says nothing. Not called with anything to say for {@link Waking#LEFT}.
		 */
		default @Nullable Component woke(ServerPlayer player, Waking why, List<ItemStack> kept, @Nullable Component said) {
			return said;
		}

		/** Every tick, for each player in this dream. */
		default void tick(ServerPlayer player) {}
	}

	/**
	 * A dream dreamed in the waking world, for one that needs what is there (other players, their
	 * towns) and so cannot have a world of its own. Pandorical rolls for it, picks it, counts the
	 * dreamer asleep and hears the wake key as for any dream; the mod does the rest: it takes them in,
	 * holds whatever of theirs it moves or changes, and puts them back. No pack is put aside, no
	 * {@link Rules} are kept and nothing is a keepsake, since what they carry stays their own.
	 *
	 * <p>It ends as they leave the server, woken by {@link Waking#LEFT}: a body in the waking world is
	 * not saved mid-dream. New in 15.64.
	 */
	interface Roaming {
		/** Whether this player could dream it now; false puts it out of tonight's draw. Changes nothing. */
		boolean ready(ServerPlayer player);

		/** Takes them in, just up from {@code bed}, or where they stood if in none. False, with nothing changed, if it could not. */
		boolean enter(ServerPlayer player, BlockPos bed);

		/** Whether they are still in it. Asked every tick; false wakes them where they are. */
		boolean holds(ServerPlayer player);

		/**
		 * The way out, done before this returns: themselves again, set down where they lay. False to
		 * refuse, and then they dream on. Pandorical lays them back in bed after, if it is still dark.
		 */
		boolean leave(ServerPlayer player, Waking why);
	}

	/**
	 * One dream.
	 *
	 * @param id              the dream's own id, which also names its settings
	 * @param name            shown on the settings page
	 * @param dimension       where it is dreamed; registered as a {@link RealmApi.Trait#HOLDS_PACK} realm.
	 *                        Null for a {@link #roaming} one
	 * @param enabledByDefault whether it is dreamed before an op says
	 * @param defaultWeight   0 to 100: how often against the other dreams, before an op says
	 * @param arrival         where this player lands in this level, or null for nowhere yet, which is a
	 *                        night without this dream. Asked only for the dream picked, as they fall
	 *                        asleep, so it may take its time finding ground
	 * @param keepsake        what comes back with them; everything else they carry is the dream's
	 * @param roaming         how a dream in the waking world takes them in and out; null for one with a
	 *                        world of its own
	 */
	record Dream(Identifier id, Component name, @Nullable ResourceKey<Level> dimension, boolean enabledByDefault, int defaultWeight,
			BiFunction<ServerPlayer, ServerLevel, @Nullable Vec3> arrival, Predicate<ItemStack> keepsake, Rules rules, Hooks hooks,
			@Nullable Roaming roaming) {
		/** A dream with a world of its own. */
		public Dream(Identifier id, Component name, ResourceKey<Level> dimension, boolean enabledByDefault, int defaultWeight,
				BiFunction<ServerPlayer, ServerLevel, @Nullable Vec3> arrival, Predicate<ItemStack> keepsake, Rules rules, Hooks hooks) {
			this(id, name, dimension, enabledByDefault, defaultWeight, arrival, keepsake, rules, hooks, null);
		}

		/** A dream in the waking world: see {@link Roaming}. New in 15.64. */
		public static Dream roaming(Identifier id, Component name, boolean enabledByDefault, int defaultWeight, Roaming roaming, Hooks hooks) {
			return new Dream(id, name, null, enabledByDefault, defaultWeight, (player, level) -> null, null, null, hooks,
				Objects.requireNonNull(roaming, "roaming"));
		}

		public Dream {
			Objects.requireNonNull(id, "id");
			Objects.requireNonNull(name, "name");
			if (roaming == null) Objects.requireNonNull(dimension, "dimension");
			Objects.requireNonNull(arrival, "arrival");
			if (keepsake == null) keepsake = stack -> false;
			if (rules == null) rules = Rules.DEFAULT;
			if (hooks == null) hooks = Hooks.NONE;
			defaultWeight = Math.clamp(defaultWeight, 0, 100);
		}
	}

	/** What a mod moving onto this hands over for a player it had dreaming: see {@link #adopt}. */
	record Dreamer(Identifier dream, Home home, BlockPos bed, Pack pack) {}

	/** Once, at init. A second dream with the same id is refused. */
	void register(Dream dream);

	/** Every dream registered, in the order they were. */
	List<Dream> all();

	@Nullable Dream byId(Identifier id);

	/** Whether this player is dreaming now. */
	boolean dreaming(ServerPlayer player);

	/** Whether this player is dreaming this dream now. */
	boolean dreaming(ServerPlayer player, Identifier dream);

	/** The dream this player is in, or null. */
	@Nullable Dream dreamOf(ServerPlayer player);

	/**
	 * Into a dream now, as if asleep long enough, from a bed or not: {@code which}, or with null one
	 * picked by weight among those enabled. False, with nothing changed, if they are dreaming or held
	 * already, or there is nowhere to land.
	 */
	boolean dreamNow(ServerPlayer player, @Nullable Identifier which);

	/** Back to where they lay down, their pack and the keepsakes with them. False if they were not dreaming. */
	boolean wake(ServerPlayer player, Waking why);

	/**
	 * A mod that kept its own dreamers before it moved onto this hands one over, at their join: from
	 * then on Pandorical holds them, and wakes them as its own. Nothing changes if they are dreaming already.
	 */
	void adopt(ServerPlayer player, Dreamer dreamer);

	/** And their nights: the dreamless nights in a row, and the game time of their last roll (null for none). */
	void adoptNights(ServerPlayer player, int dryNights, @Nullable Long lastRolled);

	/**
	 * Values a mod kept for its dream before it moved onto this (on or off, chance per night, more per
	 * dreamless night), taken for each that Pandorical holds none of yet, so an op's choice survives
	 * the move once and is never taken over again. Null leaves one alone.
	 */
	void carryOver(MinecraftServer server, @Nullable Boolean on, @Nullable Integer chance, @Nullable Integer growth);
}
