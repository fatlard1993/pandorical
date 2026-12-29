package justfatlard.pandorical.api;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * How a program's {@code sail to <place>} reaches whatever mod has ships. Pandorical has none: a mod
 * that does provides a {@link Provider} at init, and any worker's program can then ask for a voyage.
 * With no provider the step fails, saying so.
 *
 * <pre>{@code
 * PandoricalApi.sailing().provide((worker, to, passenger, fare) -> Taxi.setOut(worker, to, passenger, fare));
 * }</pre>
 *
 * New in 15.57.
 */
public interface SailingApi {
	/** Sets the one mod that sails ships here; a later one replaces an earlier. */
	void provide(Provider provider);

	/** Whether any mod here sails ships. */
	boolean available();

	/** Whether this player is already aboard the ship this worker would sail; false when nothing here sails ships. New in 15.58. */
	boolean aboard(Worker worker, ServerPlayer player);

	/** Asks for a voyage, or null when nothing here sails ships and the fare is still the caller's. */
	@Nullable Voyage setOut(Worker worker, String to, @Nullable ServerPlayer passenger, ItemStack fare);

	@FunctionalInterface
	interface Provider {
		/**
		 * Begins a voyage to a named place with this worker at the helm, with no more right to a ship
		 * than its {@link Worker#owner owner} has. One that cannot begin is returned already
		 * {@link State#FAILED}.
		 *
		 * <p>The fare is the provider's from this call on, already out of the worker's hand: put into it
		 * with {@link Worker#hold} on arrival, or given back to the passenger on failure, once, through a
		 * server stop as well. The voyage carries itself on: the worker's program may be interrupted, or
		 * the worker gone, without its being told.
		 *
		 * @param passenger who asked to be taken, or null for a voyage with nobody to carry
		 * @param fare what the passenger paid, empty for nothing
		 */
		Voyage setOut(Worker worker, String to, @Nullable ServerPlayer passenger, ItemStack fare);

		/**
		 * Whether this player is already aboard the ship this worker would sail. Whoever calls her over
		 * with a horn is a passenger only if so; otherwise she comes with nobody to carry. New in 15.58.
		 */
		default boolean aboard(Worker worker, ServerPlayer player) {
			return false;
		}

		/**
		 * The moored ship whose own block holds up feet at this spot, or null, as for a quay or a plank laid
		 * over her. In port a deck is the world's own blocks, and only the mod that sails her knows whose
		 * they are; {@link Home} asks, to bring somebody back aboard after she has sailed. New in 15.64.
		 */
		default @Nullable Entity mooredUnder(ServerLevel level, Vec3 feet) {
			return null;
		}
	}

	enum State { UNDER_WAY, ARRIVED, FAILED }

	/** A voyage as the program waiting on it sees it. */
	interface Voyage {
		State state();

		/** Why it failed, in words for the worker's owner; empty unless it did. */
		String why();

		/** The program was taken away or changed: bring her to a stop somewhere safe and end as failed. */
		void abandon(String why);
	}
}
