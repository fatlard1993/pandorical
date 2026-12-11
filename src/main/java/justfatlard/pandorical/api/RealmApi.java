package justfatlard.pandorical.api;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;

/**
 * What kind of world a dimension is, for every mod to read the same way: an arena, a classroom, a
 * workshop, a dream. A mod registers its dimensions once at init with the traits that say what
 * the rest of the suite must know about them, and anybody asks {@link #of} instead of keeping its
 * own list of other mods' namespaces.
 *
 * <p>Pandorical acts on {@link Trait#DOORS_ONLY} itself: no teleport crosses into or out of such a
 * realm except through its own door (see {@link VisitApi}). The other traits are for mods to read.
 */
public interface RealmApi {
	enum Trait {
		/** Holds the player's own things aside while they are there, and hands them back on the way out. */
		HOLDS_PACK,
		/** Entered and left only by its own way in: no teleport, command or other mod's, crosses its edge. */
		DOORS_ONLY,
		/**
		 * Closed to the outside: nothing is sent in or out of it (mail, parcels, visits by other mods'
		 * doors). Pandorical does not enforce this, as it does not enforce {@link #HOLDS_PACK}: each
		 * mod that sends, trades or carries must check it. About a player, ask
		 * {@link PandoricalApi#isClosed}, which counts a player held at the gate too; about a world,
		 * {@link RealmApi#has(Level, Trait)}.
		 */
		SEALED,
		/** Its ground is thrown away when it is done with: nothing left there, no home or waypoint set there, is kept. */
		EPHEMERAL
	}

	/**
	 * One kind of world. {@code covers} says which dimensions are this realm; it is asked often,
	 * so answer cheaply.
	 */
	record Realm(Identifier id, Component name, Predicate<ResourceKey<Level>> covers, Set<Trait> traits) {
		public Realm {
			Objects.requireNonNull(id, "id");
			Objects.requireNonNull(name, "name");
			Objects.requireNonNull(covers, "covers");
			traits = traits.isEmpty() ? Set.of() : Set.copyOf(EnumSet.copyOf(traits));
		}

		/** A realm of exactly these dimensions. */
		public static Realm covering(Identifier id, Component name, Set<ResourceKey<Level>> dimensions, Trait... traits) {
			Set<ResourceKey<Level>> mine = Set.copyOf(dimensions);
			return new Realm(id, name, mine::contains, traits.length == 0 ? Set.of() : EnumSet.of(traits[0], traits));
		}

		public boolean has(Trait trait) {
			return traits.contains(trait);
		}
	}

	/** Once, at init. A second realm with the same id is refused. Where two cover one dimension, the first registered wins. */
	void register(Realm realm);

	/** The realm this dimension is, or null for an ordinary world. */
	@Nullable Realm of(ResourceKey<Level> dimension);

	/** Whether the realm this level is has the trait; false for an ordinary world. */
	boolean has(Level level, Trait trait);

	boolean has(ResourceKey<Level> dimension, Trait trait);

	/** Every realm registered, in the order they were. */
	List<Realm> all();
}
