package justfatlard.pandorical.maps;

import justfatlard.pandorical.api.MapMarker;
import justfatlard.pandorical.api.MapsApi;
import justfatlard.pandorical.api.PandoricalApi;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

/**
 * The markers mods publish for every map, gathered from each kind's source at most every
 * {@link #ASK_EVERY_TICKS} and filtered by the rules every map owes. See {@link MapsApi}.
 */
public final class MapMarkers {
	private static final Logger LOGGER = LoggerFactory.getLogger("pandorical");
	/** How stale a kind's markers may be before its source is asked again. */
	static final int ASK_EVERY_TICKS = 100;

	private record Source(MapMarker.Kind kind, Function<MinecraftServer, ? extends Collection<MapMarker>> ask) {}

	/** What a source last answered, and when, by the server's tick count. */
	private record Gathered(List<MapMarker> markers, int at) {}

	private static final Map<String, Source> SOURCES = new LinkedHashMap<>();
	private static final List<MapsApi.MarkerHider> HIDERS = new CopyOnWriteArrayList<>();
	private static final Map<String, Gathered> GATHERED = new ConcurrentHashMap<>();
	/** Kinds whose source, or a hider, has thrown: logged once each. */
	private static final Set<String> COMPLAINED = ConcurrentHashMap.newKeySet();

	private MapMarkers() {}

	public static void register() {
		// Each world is a new server in the same JVM: the last one's markers are not this one's.
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> forgetAll());
	}

	public static void forgetAll() {
		GATHERED.clear();
		COMPLAINED.clear();
	}

	static synchronized void publish(MapMarker.Kind kind, Function<MinecraftServer, ? extends Collection<MapMarker>> source) {
		if (kind == null || source == null) throw new IllegalArgumentException("a marker kind and its source");
		if (SOURCES.put(kind.id(), new Source(kind, source)) != null) {
			LOGGER.warn("Map marker kind {} was published twice; the second source replaces the first", kind.id());
		}
		GATHERED.remove(kind.id());
	}

	static void changed(String kind) {
		GATHERED.remove(kind);
	}

	static void hide(MapsApi.MarkerHider hider) {
		if (hider == null) throw new IllegalArgumentException("a hider");
		HIDERS.add(hider);
	}

	static synchronized List<MapMarker.Kind> kinds() {
		return SOURCES.values().stream().map(Source::kind).toList();
	}

	static synchronized MapMarker.Kind kind(String id) {
		Source source = SOURCES.get(id);
		return source == null ? null : source.kind();
	}

	static List<MapMarker> forViewer(ServerPlayer viewer) {
		// Somebody still at the gate has not been let into the world, and its places are part of it.
		if (PandoricalApi.isHeld(viewer)) return List.of();
		UUID who = viewer.getUUID();
		return shown(viewer.level().getServer(), marker -> marker.visibleTo(who));
	}

	static List<MapMarker> forEveryone(MinecraftServer server) {
		return shown(server, MapMarker::forEveryone);
	}

	private static List<MapMarker> shown(MinecraftServer server, java.util.function.Predicate<MapMarker> may) {
		List<MapMarker> out = new ArrayList<>();
		for (MapMarker marker : gathered(server)) {
			if (!may.test(marker)) continue;
			if (marker.about() != null && !MapVisibility.INSTANCE.shown(server, marker.about())) continue;
			if (hidden(marker)) continue;
			out.add(marker);
		}
		return out;
	}

	private static boolean hidden(MapMarker marker) {
		for (MapsApi.MarkerHider hider : HIDERS) {
			try {
				if (hider.hides(marker.dimension(), marker.x(), marker.z())) return true;
			} catch (RuntimeException | LinkageError e) {
				// A hider that cannot answer is keeping something secret it can no longer describe.
				if (COMPLAINED.add("hider " + hider.getClass().getName())) {
					LOGGER.warn("A map marker hider ({}) threw, so the markers it was asked about are hidden", hider.getClass().getName(), e);
				}
				return true;
			}
		}
		return false;
	}

	/** Every marker of every kind, each kind asked again when it has gone stale; on the server thread. */
	private static List<MapMarker> gathered(MinecraftServer server) {
		List<Source> sources;
		synchronized (MapMarkers.class) {
			sources = List.copyOf(SOURCES.values());
		}
		boolean mayAsk = server.isSameThread();
		int now = server.getTickCount();
		List<MapMarker> all = new ArrayList<>();
		for (Source source : sources) {
			String id = source.kind().id();
			Gathered last = GATHERED.get(id);
			if (mayAsk && (last == null || now - last.at() >= ASK_EVERY_TICKS || now < last.at())) {
				last = new Gathered(ask(source, server), now);
				GATHERED.put(id, last);
			}
			if (last != null) all.addAll(last.markers());
		}
		return all;
	}

	private static List<MapMarker> ask(Source source, MinecraftServer server) {
		String id = source.kind().id();
		try {
			Collection<MapMarker> answer = source.ask().apply(server);
			if (answer == null) return List.of();
			List<MapMarker> markers = new ArrayList<>(answer.size());
			for (MapMarker marker : answer) {
				if (marker == null) continue;
				if (!id.equals(marker.kind())) {
					marker = new MapMarker(id, marker.id(), marker.dimension(), marker.x(), marker.z(), marker.label(),
						marker.color(), marker.about(), marker.viewers());
				}
				markers.add(marker);
			}
			COMPLAINED.remove(id);
			return List.copyOf(markers);
		} catch (RuntimeException | LinkageError e) {
			if (COMPLAINED.add(id)) LOGGER.warn("The {} map markers could not be gathered; none are shown until they can", id, e);
			return List.of();
		}
	}
}
