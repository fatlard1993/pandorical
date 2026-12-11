package justfatlard.pandorical.gametest;

import justfatlard.pandorical.api.ComponentBuilder;
import justfatlard.pandorical.api.ComponentType;
import justfatlard.pandorical.api.HudBuilder;
import justfatlard.pandorical.api.MapMarker;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.client.component.MapComponent;
import justfatlard.pandorical.client.hud.HudManager;
import justfatlard.pandorical.maps.MapVisibility;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.world.level.Level;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * The markers mods publish keep the rules every map owes, whichever map reads them: a marker kept for
 * someone else reaches nobody else, one about a player who hides from maps is gone, one in a hidden
 * area is on no map, a player held at the gate sees none, a public map sees only the public ones, and
 * a source that throws costs only its own kind. Then a HUD map is sent them and has them to draw.
 */
public final class MapMarkersKeepRules implements FabricClientGameTest {
	private static final String KIND = "pandorical-gametest:camp";
	private static final String BROKEN = "pandorical-gametest:broken";
	private static final String OVERLAY = "pandorical-gametest:markers";
	/** Far from anything another test marks, since a hider outlives the world it was added in. */
	private static final int SECRET_X = 1_000_000;

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, "pandorical", session -> {
			AtomicReference<String> complaint = new AtomicReference<>();
			AtomicBoolean held = new AtomicBoolean(false);
			UUID someoneElse = UUID.randomUUID();

			session.onServer(server -> {
				// The player is the server thread's to ask about
				UUID me = session.player().getUUID();
				PandoricalApi.heldWhile(player -> held.get());
				PandoricalApi.maps().hideMarkers((dimension, x, z) -> x >= SECRET_X && x < SECRET_X + 16);
				PandoricalApi.maps().markers(new MapMarker.Kind(KIND, "Camps", 0xFFFFAA00, "minecraft:orange_banner"), s -> List.of(
					MapMarker.at(KIND, "open", Level.OVERWORLD, 10, 20, "Open"),
					MapMarker.at(KIND, "mine", Level.OVERWORLD, 11, 21, "Mine").onlyFor(Set.of(me)),
					MapMarker.at(KIND, "theirs", Level.OVERWORLD, 12, 22, "Theirs").onlyFor(Set.of(someoneElse)),
					MapMarker.at(KIND, "about-me", Level.OVERWORLD, 13, 23, "My home").about(me),
					MapMarker.at(KIND, "secret", Level.OVERWORLD, SECRET_X + 3, 0, "Secret")));
				PandoricalApi.maps().markers(new MapMarker.Kind(BROKEN, "Broken", 0, null), s -> {
					throw new IllegalStateException("a source that cannot answer, on purpose");
				});

				List<String> mine = labels(PandoricalApi.maps().markersFor(session.player()));
				List<String> everyones = labels(PandoricalApi.maps().markersForEveryone(server));
				if (!mine.equals(List.of("Open", "Mine", "My home"))) {
					complaint.set("a player should see the open camp, their own and their home, not " + mine);
				} else if (!everyones.equals(List.of("Open", "My home"))) {
					complaint.set("a public map should see only what everyone may, not " + everyones);
				} else if (PandoricalApi.maps().markerKind(KIND) == null || PandoricalApi.maps().markerKind(KIND).color() != 0xFFFFAA00) {
					complaint.set("the kind is not known by its id");
				}
				if (complaint.get() != null) return;

				MapVisibility.show(session.player(), false);
				try {
					if (labels(PandoricalApi.maps().markersForEveryone(server)).contains("My home")) {
						complaint.set("a player who hides from maps still has their home on one");
					}
				} finally {
					MapVisibility.show(session.player(), true);
				}
				if (complaint.get() != null) return;

				held.set(true);
				try {
					if (!PandoricalApi.maps().markersFor(session.player()).isEmpty()) {
						complaint.set("a player held at the gate was given the world's places");
					}
				} finally {
					held.set(false);
				}
			});
			check(complaint.get());

			// What the server would send for them reaches a HUD map, which keeps all three to draw.
			session.onServer(server -> PandoricalApi.hud().show(session.player(), new HudBuilder(OVERLAY)
				.anchor("top_left")
				.component(new ComponentBuilder("map", ComponentType.MAP).bounds(0, 0, 64, 64)
					.prop(ComponentType.PROP_MAP_MARKERS, "0,0,-1,minecraft:orange_banner;20,-20,-22016,;40,40,-1,nonsense:sprite"))
				.build()));
			context.waitFor(client -> HudManager.getActiveOverlays().containsKey(OVERLAY));
			int drawn = context.computeOnClient(client ->
				((MapComponent) HudManager.getActiveOverlays().get(OVERLAY).componentIndex.get("map")).markerCount());
			session.onServer(server -> PandoricalApi.hud().hide(session.player(), OVERLAY));
			check(drawn == 3 ? null : "the HUD map kept " + drawn + " of the three markers it was sent");
		});
	}

	private static List<String> labels(List<MapMarker> markers) {
		return markers.stream().filter(m -> m.kind().equals(KIND) || m.kind().equals(BROKEN)).map(MapMarker::label).toList();
	}

	private static void check(String complaint) {
		if (complaint != null) throw new AssertionError(complaint);
	}
}
