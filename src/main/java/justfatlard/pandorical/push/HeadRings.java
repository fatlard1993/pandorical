package justfatlard.pandorical.push;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import justfatlard.pandorical.api.HeadRingApi;
import justfatlard.pandorical.protocol.EntityHeadRingS2C;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

public final class HeadRings implements HeadRingApi {
	public static final HeadRings INSTANCE = new HeadRings();

	private record Worn(Entity entity, Identifier texture) {}

	private final Map<UUID, Worn> worn = new ConcurrentHashMap<>();

	private HeadRings() {}

	@Override
	public void set(Entity entity, Identifier texture) {
		if (entity == null || texture == null) return;
		Worn before = worn.put(entity.getUUID(), new Worn(entity, texture));
		if (before != null && before.entity() == entity && before.texture().equals(texture)) return;
		for (ServerPlayer player : PlayerLookup.tracking(entity)) send(player, entity, texture.toString());
	}

	@Override
	public void clear(Entity entity) {
		if (entity == null || worn.remove(entity.getUUID()) == null) return;
		for (ServerPlayer player : PlayerLookup.tracking(entity)) send(player, entity, "");
	}

	private static void send(ServerPlayer player, Entity entity, String texture) {
		if (ServerPlayNetworking.canSend(player, EntityHeadRingS2C.TYPE)) {
			ServerPlayNetworking.send(player, new EntityHeadRingS2C(entity.getId(), texture));
		}
	}

	/** @hidden */
	public void handleStartTracking(Entity entity, ServerPlayer player) {
		Worn ring = worn.get(entity.getUUID());
		if (ring != null) send(player, entity, ring.texture().toString());
	}

	/**
	 * Mobs come into view before a joining player's client has said what it can draw.
	 *
	 * @hidden
	 */
	public void handlePlayerReady(ServerPlayer player) {
		for (Worn ring : worn.values()) {
			if (PlayerLookup.tracking(ring.entity()).contains(player)) send(player, ring.entity(), ring.texture().toString());
		}
	}

	/**
	 * One going to another dimension has its arrival loaded before what it left is unloaded, under
	 * the same id, so only the entity that set the ring takes it away.
	 *
	 * @hidden
	 */
	public void handleEntityUnload(Entity entity) {
		worn.computeIfPresent(entity.getUUID(), (id, ring) -> ring.entity() == entity ? null : ring);
	}

	/** @hidden as the server stops, when its entities are not unloaded one by one */
	public void forgetAll() {
		worn.clear();
	}
}
