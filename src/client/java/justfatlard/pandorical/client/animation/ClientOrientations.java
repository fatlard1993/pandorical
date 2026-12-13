package justfatlard.pandorical.client.animation;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import justfatlard.pandorical.client.settings.ClientPrefs;
import justfatlard.pandorical.client.api.ClientSettingsApi;
import justfatlard.pandorical.protocol.EntityOrientationS2C;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.entity.vehicle.minecart.NewMinecartBehavior;
import org.joml.Quaternionf;
import org.joml.Quaternionfc;
import org.jspecify.annotations.Nullable;

/**
 * How each turned entity is turned, by network id, eased from where it was drawn to where it was
 * last told over a tick, since the server tells only when it has turned by a degree or more.
 *
 * <p>A turn is taken up when the entity is drawn where it was told, not when the word arrives. A
 * minecart is drawn {@link NewMinecartBehavior#POS_ROT_LERP_TICKS} ticks behind the server, playing
 * back the steps it was sent, while its turn came straight away: a cart coming down a wall onto
 * the floor was drawn level three ticks before it got there, and its rider, still going down the
 * wall, had their view tipped back to the level, facing back up the track.
 */
public final class ClientOrientations {
	private ClientOrientations() {}

	private static final String ROLL_KEY = "rider_view_turns";
	private static final float MILLIS_PER_TICK = 50F;

	/** @param at client wall-clock millis the turn toward {@code to} began */
	private record Turn(Quaternionf from, Quaternionf to, long at) {
		Quaternionf at(long now) {
			float done = Math.clamp((now - at) / MILLIS_PER_TICK, 0F, 1F);
			return new Quaternionf(from).slerp(to, done);
		}
	}

	private static final Map<Integer, Turn> TURNED = new ConcurrentHashMap<>();
	/** Word of a turn held until the entity is drawn where it was told, by network id, in the order it came. */
	private static final Map<Integer, Deque<Held>> HELD = new ConcurrentHashMap<>();
	private static Boolean viewTurns;
	private static long ticks;

	private record Held(EntityOrientationS2C payload, long due) {}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			ticks++;
			takeUpDue();
		});
	}

	/** On Pandorical's page, under the heading {@link justfatlard.pandorical.client.settings.PandoricalPage} has open. */
	public static void settings(ClientSettingsApi.Group group) {
		group.toggle(ROLL_KEY, "Riders' view turns",
			"Riding something turned upside down or on end, the view turns with it; off keeps it level",
			ClientOrientations::viewTurns, ClientOrientations::setViewTurns);
	}

	public static boolean viewTurns() {
		if (viewTurns == null) viewTurns = ClientPrefs.getBoolean(ROLL_KEY, true);
		return viewTurns;
	}

	private static void setViewTurns(boolean on) {
		viewTurns = on;
		ClientPrefs.set(ROLL_KEY, on);
	}

	public static void handle(EntityOrientationS2C payload) {
		int behind = drawnBehind(payload.entityId());
		Deque<Held> held = HELD.get(payload.entityId());
		if (behind <= 0 && (held == null || held.isEmpty())) {
			takeUp(payload);
			return;
		}
		HELD.computeIfAbsent(payload.entityId(), id -> new ArrayDeque<>()).add(new Held(payload, ticks + behind));
	}

	/** Ticks the entity is drawn behind where the server has it: a minecart plays back the steps it was sent. */
	private static int drawnBehind(int entityId) {
		Minecraft client = Minecraft.getInstance();
		Entity entity = client.level == null ? null : client.level.getEntity(entityId);
		return entity instanceof AbstractMinecart cart && cart.getBehavior() instanceof NewMinecartBehavior
			? NewMinecartBehavior.POS_ROT_LERP_TICKS : 0;
	}

	private static void takeUpDue() {
		for (Iterator<Map.Entry<Integer, Deque<Held>>> it = HELD.entrySet().iterator(); it.hasNext();) {
			Deque<Held> held = it.next().getValue();
			while (!held.isEmpty() && held.peekFirst().due() <= ticks) takeUp(held.pollFirst().payload());
			if (held.isEmpty()) it.remove();
		}
	}

	private static void takeUp(EntityOrientationS2C payload) {
		if (!payload.oriented()) {
			TURNED.remove(payload.entityId());
			return;
		}
		Quaternionf to = new Quaternionf(payload.x(), payload.y(), payload.z(), payload.w()).normalize();
		if (!to.isFinite()) return;
		long now = System.currentTimeMillis();
		Turn was = TURNED.get(payload.entityId());
		TURNED.put(payload.entityId(), new Turn(was == null ? new Quaternionf(to) : was.at(now), to, now));
	}

	/** How it is turned as of now, or null if it is not. */
	public static @Nullable Quaternionfc now(int entityId) {
		Turn turn = TURNED.get(entityId);
		return turn == null ? null : turn.at(System.currentTimeMillis());
	}

	public static void forget(int entityId) {
		TURNED.remove(entityId);
		HELD.remove(entityId);
	}

	public static void clearAll() {
		TURNED.clear();
		HELD.clear();
	}
}
