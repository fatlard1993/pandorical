package justfatlard.pandorical.api;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.Collection;
import java.util.Set;
import java.util.UUID;

/**
 * A place worth a mark on every map: a shared place, a portal, a ship, a village. Published by the mod
 * that knows about it through {@link MapsApi#markers}, and drawn by whichever maps are installed, the
 * minimap and the web map among them, none of which needs to know the mod that made it.
 *
 * @param kind      the {@link Kind} it is one of, by id
 * @param id        what it is called within its kind, kept from one asking to the next
 * @param label     what a map names it by, or null
 * @param color     its colour as ARGB, or 0 for its kind's
 * @param about     the player it would give away, a home's owner say: left off every map while that
 *                  player has turned off "Show me on maps", or null when it gives nobody away
 * @param viewers   who may see it, or null for everyone: a map anyone can read, as the web map is,
 *                  shows only the markers everyone may see
 */
public record MapMarker(String kind, String id, ResourceKey<Level> dimension, int x, int z, String label,
		int color, UUID about, Set<UUID> viewers) {

	public MapMarker {
		if (kind == null || id == null || dimension == null) throw new IllegalArgumentException("a marker needs a kind, an id and a dimension");
		viewers = viewers == null ? null : Set.copyOf(viewers);
	}

	/** A marker everyone may see, in its kind's colour. */
	public static MapMarker at(String kind, String id, ResourceKey<Level> dimension, int x, int z, String label) {
		return new MapMarker(kind, id, dimension, x, z, label, 0, null, null);
	}

	/** In a colour of its own, as ARGB; an alpha of 0 is taken as opaque. */
	public MapMarker color(int argb) {
		if (argb != 0 && (argb >>> 24) == 0) argb |= 0xFF000000;
		return new MapMarker(kind, id, dimension, x, z, label, argb, about, viewers);
	}

	/** Left off every map while {@code player} has asked not to be shown on maps. */
	public MapMarker about(UUID player) {
		return new MapMarker(kind, id, dimension, x, z, label, color, player, viewers);
	}

	/** Seen only by these players: a place somebody keeps for themselves, say. */
	public MapMarker onlyFor(Collection<UUID> players) {
		return new MapMarker(kind, id, dimension, x, z, label, color, about, Set.copyOf(players));
	}

	/** Whether everyone may see it. */
	public boolean forEveryone() {
		return viewers == null;
	}

	/** Whether this player may see it, before anything else is asked: hidden areas, the gate. */
	public boolean visibleTo(UUID viewer) {
		return viewers == null || viewers.contains(viewer);
	}

	/**
	 * A kind of marker, and how a map draws one it was never told about.
	 *
	 * @param id    namespaced, the mod's own: {@code tp-me-plz:place}
	 * @param name  what a map calls the lot of them, in a legend or a layer list: "Shared places"
	 * @param color ARGB, for a marker that brings no colour of its own
	 * @param icon  one of vanilla's map decorations, by id ({@code minecraft:red_banner},
	 *              {@code minecraft:plains_village}), for a map that draws them, or null for a dot
	 *              in the marker's colour; an id the client has no sprite for is drawn as the dot
	 */
	public record Kind(String id, String name, int color, String icon) {
		public Kind {
			if (id == null || !id.contains(":")) throw new IllegalArgumentException("a marker kind's id is namespaced, not " + id);
			if (name == null) name = id;
			if ((color >>> 24) == 0) color |= 0xFF000000;
		}
	}
}
