package justfatlard.pandorical.api;

import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

/**
 * What maps show: whether a player wants to be on them, and the markers mods publish for every map.
 *
 * <p>Whether to be shown is each player's own choice, on Pandorical's page of their settings, on until
 * they turn it off; it covers their position and their home. A map should also leave off spectators and
 * invisible players, which this does not decide.
 *
 * <p>Markers are published by the mod that knows the place (a shared place, a portal, a ship) and read
 * by any map, so a new kind shows on the minimap and the web map without either knowing its mod.
 * Pandorical applies the rules every map owes: who a marker is for, the player it would give away,
 * the areas a mod has hidden, and a player still held at the gate, who sees none.
 */
public interface MapsApi {
    /** Works for a player who is offline, which a map of homes needs. */
    boolean shown(MinecraftServer server, UUID player);

    /**
     * Publishes a kind of marker. {@code source} is asked for every marker of the kind, in every
     * dimension, on the server thread, at most every few seconds unless {@link #markersChanged} says
     * sooner. It must be cheap: no file reads and no chunk loads, so keep what it answers in memory.
     * Registering a kind again replaces its source. A source that throws counts as having no markers
     * until it answers again, and is logged once.
     *
     * @since 15.47.0
     */
    void markers(MapMarker.Kind kind, Function<MinecraftServer, ? extends Collection<MapMarker>> source);

    /** Asks the kind's source again at the next reading, for a change worth showing at once. @since 15.47.0 */
    void markersChanged(String kind);

    /**
     * An area no map may mark: a secret base. Asked about every marker every map reads; keep it cheap.
     * A hider that throws hides the marker it was asked about.
     *
     * @since 15.47.0
     */
    void hideMarkers(MarkerHider hider);

    /**
     * Every marker this player may see, in every dimension: none while they are held at the gate.
     * Read on the server thread; elsewhere it answers what was last gathered.
     *
     * @since 15.47.0
     */
    List<MapMarker> markersFor(ServerPlayer viewer);

    /** Every marker everyone may see, for a map anybody can read. @since 15.47.0 */
    List<MapMarker> markersForEveryone(MinecraftServer server);

    /** The kinds published, in the order they were. @since 15.47.0 */
    List<MapMarker.Kind> markerKinds();

    /** The kind with this id, or null. @since 15.47.0 */
    MapMarker.Kind markerKind(String id);

    /** @since 15.47.0 */
    @FunctionalInterface
    interface MarkerHider {
        boolean hides(ResourceKey<Level> dimension, int x, int z);
    }
}
