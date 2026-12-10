package justfatlard.pandorical.realm;

import justfatlard.pandorical.Pandorical;
import justfatlard.pandorical.api.RealmApi;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

public final class Realms implements RealmApi {
	public static final Realms INSTANCE = new Realms();

	private Realms() {}

	private final List<Realm> realms = new CopyOnWriteArrayList<>();
	private final Set<Realm> failed = ConcurrentHashMap.newKeySet();

	@Override
	public synchronized void register(Realm realm) {
		Objects.requireNonNull(realm, "realm");
		for (Realm known : realms) {
			if (known.id().equals(realm.id())) throw new IllegalArgumentException("A realm " + realm.id() + " is registered already");
		}
		realms.add(realm);
	}

	@Override
	public @Nullable Realm of(ResourceKey<Level> dimension) {
		for (Realm realm : realms) {
			try {
				if (realm.covers().test(dimension)) return realm;
			} catch (RuntimeException e) {
				if (failed.add(realm)) Pandorical.LOGGER.error("Realm {} failed to say whether it covers {}; it is skipped wherever it fails",
					realm.id(), dimension.identifier(), e);
			}
		}
		return null;
	}

	@Override
	public boolean has(Level level, Trait trait) {
		return has(level.dimension(), trait);
	}

	@Override
	public boolean has(ResourceKey<Level> dimension, Trait trait) {
		Realm realm = of(dimension);
		return realm != null && realm.has(trait);
	}

	@Override
	public List<Realm> all() {
		return List.copyOf(realms);
	}
}
