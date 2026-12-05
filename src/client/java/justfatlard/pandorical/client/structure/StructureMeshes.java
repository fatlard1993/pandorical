package justfatlard.pandorical.client.structure;

import justfatlard.pandorical.Pandorical;
import justfatlard.pandorical.client.structure.StructureManager.ClientStructure;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.multiplayer.ClientLevel;
import org.jspecify.annotations.Nullable;

/**
 * When a structure's baked mesh is made, baked again and given up.
 *
 * <ul>
 *   <li>Baked the first frame a structure is on screen, and never for one that is not.
 *   <li>Baked again the next frame it is drawn after its blocks or drawings change, the world it is
 *       in changes, the block models reload, or the ambient occlusion or leaves options change.
 *   <li>Its light is compared with the world's every {@link #MOVING_CHECK_TICKS} ticks while it
 *       moves and every {@link #STILL_CHECK_TICKS} while it stands. The light it carries, its own
 *       lamps' and the light blocks a mod moves along with it, is held steady and never counts
 *       ({@link CarriedLight}), so a lit ship sailing open water is not baked again for its own
 *       light. Light from outside two levels off somewhere bakes it again, no more often than every
 *       {@link #RELIGHT_TICKS} ticks (a lit harbour going by, a torch carried across the deck);
 *       a level off somewhere, no more often than every {@link #DRIFT_TICKS}.
 *   <li>Freed when the structure is despawned or replaced, when the client leaves the server, and
 *       when it is baked again.
 * </ul>
 *
 * <p>A structure is drawn block by block instead ({@link StructureRenderer}'s old way) when meshes
 * are left out ({@code -Dpandorical.skip=structuremeshes}), when LambDynamicLights is installed
 * (its light hook would be handed a mesh's relative positions), when the frame's feature pass has
 * been replaced ({@link StructureMeshRenderer#working}), and for any structure whose bake failed,
 * until its blocks change.
 */
public final class StructureMeshes {
	private StructureMeshes() {}

	static final int MOVING_CHECK_TICKS = 2;
	static final int STILL_CHECK_TICKS = 5;
	static final int RELIGHT_TICKS = 10;
	static final int DRIFT_TICKS = 100;

	/** Every bake since the game started, for the gametests. */
	private static long bakes;

	public static long bakes() {
		return bakes;
	}

	private static boolean enabled;

	/** At client init, unless meshes are left out; before the game renderer is made. */
	public static void register() {
		if (FabricLoader.getInstance().isModLoaded("lambdynlights")) {
			Pandorical.LOGGER.info("[pandorical] LambDynamicLights is installed: structures are drawn block by block, so its lights reach them");
			return;
		}
		StructureMeshRenderer.register();
		enabled = true;
	}

	/** Whether structures are drawn from meshes at all. */
	public static boolean active() {
		return enabled && StructureMeshRenderer.working();
	}

	/**
	 * The mesh to draw this structure with this frame, baked or baked again first if it has gone
	 * stale; null to draw it block by block. On the render thread, for a structure on screen.
	 */
	static @Nullable StructureMesh meshFor(ClientStructure structure, ClientLevel level) {
		if (!active()) {
			structure.releaseMesh();
			return null;
		}
		StructureMesh.Key key = StructureMesh.Key.of(structure, level);
		if (key.equals(structure.meshFailed)) return null;
		int tick = StructureManager.ticks();
		StructureMesh mesh = structure.mesh;
		if (mesh != null && mesh.key.equals(key)) {
			int every = structure.lastTick().equals(structure.thisTick()) ? STILL_CHECK_TICKS : MOVING_CHECK_TICKS;
			if (mesh.light != StructureMesh.Light.CHANGED && tick - mesh.checkedTick >= every) {
				mesh.checkedTick = tick;
				mesh.light = mesh.lightNow(structure, level);
			}
			int since = tick - mesh.bakedTick;
			boolean due = switch (mesh.light) {
				case HOLDS -> false;
				case DRIFTED -> since >= DRIFT_TICKS;
				case CHANGED -> since >= RELIGHT_TICKS;
			};
			if (!due) return mesh;
		}
		return rebake(structure, level, key, tick);
	}

	private static @Nullable StructureMesh rebake(ClientStructure structure, ClientLevel level, StructureMesh.Key key, int tick) {
		StructureMesh baked;
		try {
			baked = StructureMesh.bake(structure, level, key, tick);
			bakes++;
		} catch (RuntimeException e) {
			// A model that cannot be drawn with neighbours, say; block by block until the blocks change.
			Pandorical.LOGGER.warn("[pandorical] a structure could not be baked into a mesh; drawing it block by block", e);
			structure.releaseMesh();
			structure.meshFailed = key;
			return null;
		}
		structure.releaseMesh();
		structure.mesh = baked;
		structure.meshFailed = null;
		return baked;
	}
}
