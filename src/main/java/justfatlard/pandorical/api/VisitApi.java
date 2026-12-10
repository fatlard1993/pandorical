package justfatlard.pandorical.api;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * A player on a visit to a mod's world (an arena, a classroom, a workshop, a dream), held there by
 * that mod until its way out hands back what it put aside. The mod says so with a {@link Keeper};
 * anybody with somewhere a player has to be that outranks the visit asks {@link #leave}, and gets
 * them out the mod's own way instead of a teleport it would refuse or undo.
 *
 * <p>Pandorical keeps the edge of every {@link RealmApi.Trait#DOORS_ONLY} realm: a teleport across it,
 * by command or by any mod, is refused with the keeper's reason unless it goes {@link #throughDoor}.
 * One that would take a held player out, where their keeper {@link Keeper#mayLeave lets them go},
 * asks the player instead: {@link #offerLeave}.
 *
 * <p>All of it runs on the server thread. New in 15.46.
 */
public interface VisitApi {
	/** Why a visit is being ended from outside. */
	enum Reason {
		/** The player asked to go. */
		PLAYER,
		/** The world they are in is ending (the game over, the dream fading). */
		WORLD_ENDED,
		/** Somewhere they have to be instead, that outranks the visit: lessons, a dream to wake from. */
		OUTRANKED,
		/** An operator's command. */
		OPERATOR
	}

	enum Result {
		/** Out of every visit, their own things back. */
		LEFT,
		/** Nobody was holding them. */
		NOT_HELD,
		/** A keeper would not let them go, or failed to; they are still held. */
		REFUSED,
		/** Dead or dying: nothing handed to a body survives the respawn, so each keeper ends the visit there. */
		DEAD
	}

	/** One mod's visits. Asked often: answer cheaply. One that throws is logged once and counted as no. */
	interface Keeper {
		/** The mod's own name for these visits, for logs: {@code pvp-dimensions-justfatlard:arena}. */
		Identifier id();

		/** Whether this player is on a visit with this keeper now. */
		boolean holds(ServerPlayer player);

		/**
		 * The whole way out, done before this returns: their own things back, set down where they came
		 * from, the visit ended. False to refuse (and then nothing changes). Nothing is said to the
		 * player about why unless the keeper wants to; that is the caller's to say.
		 */
		boolean leave(ServerPlayer player, Reason why);

		/**
		 * Whether {@link #leave} would let this player go for this reason, answered without doing
		 * anything: asked before the player is offered the way out ({@link VisitApi#offerLeave}), so a
		 * visit that will refuse (a pen held until a password, a jail) is never offered as a choice.
		 */
		default boolean mayLeave(ServerPlayer player, Reason why) {
			return true;
		}

		/**
		 * Whether this player may cross a doors-only edge to {@code to} by a teleport that is not a door,
		 * which no keeper otherwise allows: an admin going in to build, someone in an arena with no visit
		 * going home. Answer only for your own realm.
		 */
		default boolean mayCross(ServerPlayer player, ServerLevel to) {
			return false;
		}

		/**
		 * Why a teleport may not take this player across a realm's edge to {@code at} in {@code to},
		 * put to whoever asked for it, naming the right way: "Benny is in the classroom. Leaving is its
		 * own step: /learn leave". Null to say nothing. Asked of every keeper, for a player it holds or not.
		 */
		default @Nullable Component refuseTeleport(ServerPlayer player, ServerLevel to, Vec3 at) {
			return null;
		}

		/**
		 * Whether this player may step out of this visit into another mod's and come back, the visit
		 * waiting for them: see {@link SideTripApi}. A keeper that says yes is the outer one, and
		 * {@link VisitApi#leave} ends the inner visits first.
		 */
		default boolean letsStepAside(ServerPlayer player) {
			return false;
		}
	}

	/** Told a player crossed a realm's edge, once the tick it happened in is over. */
	@FunctionalInterface
	interface Crossed {
		/**
		 * @param player looked up again by id, so the one standing there now; they may have moved on
		 *               since, so check where they are before acting on it
		 * @param realm  the realm left, or entered
		 */
		void crossed(ServerPlayer player, RealmApi.Realm realm, ResourceKey<Level> from, ResourceKey<Level> to);
	}

	void register(Keeper keeper);

	/** The keeper holding this player, the innermost where one visit waits on another; null if none. */
	@Nullable Keeper heldBy(ServerPlayer player);

	/**
	 * Out of every visit, each by its own way out: anyone on a side trip called back first (from
	 * {@link SideTripApi} hosts and inner keepers), then the outer keeper. Stops at the first that
	 * refuses, so nothing is handed back from under a visit still holding them.
	 */
	Result leave(ServerPlayer player, Reason why);

	/**
	 * Asks the player whether to leave their visit to go to {@code destination}, on a vanilla dialog
	 * any client draws: "Leave the arena to go to the Overworld at 10, 64, -3?", [Leave and go] [Stay].
	 * Leave and go ends the visit by its own way ({@link #leave} for {@link Reason#PLAYER}) and, if
	 * that let them go, calls {@code afterLeaving} with the player as they are now, to make the move.
	 * Stay, or closing it, does nothing.
	 *
	 * <p>One offer per player: a new one replaces the last, and one is good for a minute and the world
	 * it was made in; an answer to any other is ignored. This is what the crossing guard shows for a
	 * teleport out of a doors-only realm, and a mod blocking its own move (a teleport menu, a trip
	 * home) offers the same.
	 *
	 * @param asker who wants them moved, worded "Benny wants to bring you to ..."; null for a move
	 *              the player asked for
	 * @return false, offering nothing, where no keeper holds them or one would not let them go
	 *         ({@link Keeper#mayLeave}): say no the way you did before
	 */
	boolean offerLeave(ServerPlayer player, @Nullable Component asker, Component destination, Consumer<ServerPlayer> afterLeaving);

	default boolean offerLeave(ServerPlayer player, Component destination, Consumer<ServerPlayer> afterLeaving) {
		return offerLeave(player, null, destination, afterLeaving);
	}

	/**
	 * A keeper's own crossing: a teleport made inside {@code trip} crosses any doors-only edge. The
	 * way in and out of a visit is made this way.
	 */
	<T> T throughDoor(Supplier<T> trip);

	default void throughDoor(Runnable trip) {
		throughDoor(() -> {
			trip.run();
			return null;
		});
	}

	/**
	 * Why a teleport may not take this player to {@code at} in {@code to}, or null where it may: the
	 * question the crossing guard asks, for a mod that moves players its own way and would rather ask
	 * first. Inside {@link #throughDoor}, always null.
	 */
	@Nullable Component teleportRefusal(ServerPlayer player, ServerLevel to, Vec3 at);

	/**
	 * Told whenever a player has left a realm, by any means, once the move is over: never from inside
	 * the teleport, where turning them round sends them through again with the rest of that teleport
	 * and recurses until the server falls over.
	 */
	void onLeftRealm(Crossed listener);

	/** Told whenever a player has come into a realm, by any means, once the move is over. */
	void onEnteredRealm(Crossed listener);
}
