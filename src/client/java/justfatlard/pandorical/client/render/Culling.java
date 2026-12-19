package justfatlard.pandorical.client.render;

import justfatlard.pandorical.Pandorical;
import justfatlard.pandorical.client.api.ClientSettingsApi;
import justfatlard.pandorical.client.settings.ClientPrefs;
import net.fabricmc.loader.api.FabricLoader;
import justfatlard.pandorical.client.settings.Pref;
import net.minecraft.client.renderer.WeatherEffectRenderer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Leaving out what cannot be seen, so the game has less to draw. Everything under the one switch
 * changes nothing on screen: rain and snow out of view, beacon beams out of view, sign text from
 * behind its board, and a map from behind its frame. Items in frames past a distance is the one
 * that shows, so it is off until a player sets it.
 */
public final class Culling {
	private Culling() {}

	private static final Pref<Boolean> UNSEEN = Pref.bool("culling_unseen", true);
	private static final Pref<Integer> FRAME_ITEMS_WITHIN = Pref.integer("culling_frame_items_within", 0);
	private static final String TAKEN = "culling_taken_from_more_culling";

	/** How many of each were left out, for tests to see the culling happen. */
	public static final AtomicLong WEATHER_COLUMNS = new AtomicLong();
	public static final AtomicLong BEAM_SECTIONS = new AtomicLong();
	public static final AtomicLong SIGN_FRONTS = new AtomicLong();
	public static final AtomicLong SIGN_BACKS = new AtomicLong();
	public static final AtomicLong FRAMED = new AtomicLong();

	public static void register() {
		takeMoreCullingSettings();
	}

	/**
	 * More Culling's settings, once, on the first start without it: its leaf modes all come to
	 * Pandorical's one, its frame level of detail to the distance items in frames are drawn within,
	 * and its rain, sign and map culling to the one switch. The rest has no counterpart here.
	 */
	private static void takeMoreCullingSettings() {
		if (ClientPrefs.getBoolean(TAKEN, false)) return;
		Path dir = FabricLoader.getInstance().getConfigDir();
		for (String name : List.of("moreculling.toml", "moreculling.json")) {
			Path file = dir.resolve(name);
			if (!Files.exists(file)) continue;
			try {
				String config = Files.readString(file);
				String leaves = value(config, "leavesCullingMode");
				if (leaves != null) LeafCulling.set(!leaves.equalsIgnoreCase("DEFAULT"));
				if ("true".equals(value(config, "useItemFrameLOD"))) {
					String range = value(config, "itemFrameLODRange");
					if (range != null) FRAME_ITEMS_WITHIN.set(Math.clamp(Integer.parseInt(range), 0, 128));
				}
				UNSEEN.set(!"false".equals(value(config, "rainCulling")) || !"false".equals(value(config, "signTextCulling"))
					|| !"false".equals(value(config, "itemFrameMapCulling")));
				Pandorical.LOGGER.info("[pandorical] culling took More Culling's settings from {}", name);
			} catch (IOException | RuntimeException e) {
				Pandorical.LOGGER.warn("[pandorical] could not read {}; culling keeps its own settings", name, e);
			}
			break;
		}
		ClientPrefs.set(TAKEN, true);
	}

	/** A setting's value in its TOML or JSON file, unquoted, or null. */
	static String value(String config, String key) {
		Matcher found = Pattern.compile("\\b\"?" + key + "\"?\\s*[=:]\\s*\"?([A-Za-z0-9_.-]+)").matcher(config);
		return found.find() ? found.group(1) : null;
	}

	public static void settings(ClientSettingsApi.Group group) {
		group.section("Culling", "Leaving out what you cannot see, so the game has less to draw", true)
			.toggle(UNSEEN.key, "Leave out what is out of sight",
				"Rain and snow and beacon beams out of view, sign text from behind its board, and a map from behind its frame; nothing on screen changes",
				UNSEEN::get, UNSEEN::set)
			.defaultsTo(true);
		LeafCulling.settings(group);
		group.number(FRAME_ITEMS_WITHIN.key, "Items in frames drawn within",
				"Items in item frames further away than this many blocks are not drawn, which spares a wall of them; 0 draws them at any distance",
				0, 128, 8, FRAME_ITEMS_WITHIN::get, FRAME_ITEMS_WITHIN::set)
			.defaultsTo(0);
	}

	public static boolean unseen() {
		return UNSEEN.get();
	}

	/** Drops the columns of rain and snow out of view, before any is built. */
	public static void weather(List<WeatherEffectRenderer.ColumnInstance> columns, Frustum frustum) {
		if (!unseen() || frustum == null) return;
		int before = columns.size();
		columns.removeIf(column -> !frustum.isVisible(
			new AABB(column.x(), column.bottomY(), column.z(), column.x() + 1, column.topY(), column.z() + 1)));
		WEATHER_COLUMNS.addAndGet(before - columns.size());
	}

	/** Whether a section of beam from {@code start} up {@code height} blocks above a beacon is in view. */
	public static boolean beamInView(BlockPos beacon, int start, int height, float radius, Frustum frustum) {
		if (!unseen() || frustum == null) return true;
		double r = Math.max(radius, 0.5F);
		double x = beacon.getX() + 0.5, z = beacon.getZ() + 0.5, y = beacon.getY() + start;
		boolean seen = frustum.isVisible(new AABB(x - r, y, z - r, x + r, y + height, z + r));
		if (!seen) BEAM_SECTIONS.incrementAndGet();
		return seen;
	}

	/**
	 * Whether the camera is in front of text drawn with {@code pose}, the camera standing at the
	 * pose's origin as it does for a block entity. Text faces along its own positive z, the side of
	 * the board it is offset to.
	 */
	public static boolean textFacesCamera(Matrix4f pose, boolean front) {
		if (!unseen()) return true;
		Vector3f camera = new Matrix4f(pose).invert().transformPosition(new Vector3f());
		boolean seen = camera.z > 0F;
		if (!seen) (front ? SIGN_FRONTS : SIGN_BACKS).incrementAndGet();
		return seen;
	}

	/** Whether a map in a frame facing {@code out} at {@code frame} can be seen from {@code camera}. */
	public static boolean mapFacesCamera(Vec3 frame, Direction out, Vec3 camera) {
		if (!unseen()) return true;
		Vec3 to = camera.subtract(frame);
		boolean seen = to.x * out.getStepX() + to.y * out.getStepY() + to.z * out.getStepZ() > 0;
		if (!seen) FRAMED.incrementAndGet();
		return seen;
	}

	/** Whether an item in a frame at {@code frame} is near enough to {@code camera} to draw. */
	public static boolean frameItemNear(Vec3 frame, Vec3 camera) {
		int within = FRAME_ITEMS_WITHIN.get();
		if (within <= 0) return true;
		boolean near = frame.distanceToSqr(camera) <= (double) within * within;
		if (!near) FRAMED.incrementAndGet();
		return near;
	}
}
