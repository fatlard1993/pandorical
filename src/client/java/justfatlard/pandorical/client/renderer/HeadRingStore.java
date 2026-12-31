package justfatlard.pandorical.client.renderer;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import justfatlard.pandorical.Pandorical;
import justfatlard.pandorical.protocol.EntityHeadRingS2C;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.resources.Identifier;

/** Dropped as an entity leaves the client's world: the server sends it again when tracking starts again. */
@Environment(EnvType.CLIENT)
public final class HeadRingStore {
	private HeadRingStore() {}

	private static final Map<Integer, Identifier> RINGS = new ConcurrentHashMap<>();

	public static void handle(EntityHeadRingS2C payload) {
		if (payload.texture().isEmpty()) {
			RINGS.remove(payload.entityId());
			return;
		}
		Identifier texture = Identifier.tryParse(payload.texture());
		if (texture == null) {
			Pandorical.LOGGER.warn("Ignoring a head ring with invalid texture id '{}'", payload.texture());
			return;
		}
		RINGS.put(payload.entityId(), texture);
	}

	public static Identifier get(int entityId) {
		return RINGS.get(entityId);
	}

	public static void forget(int entityId) {
		RINGS.remove(entityId);
	}

	public static void clear() {
		RINGS.clear();
	}
}
