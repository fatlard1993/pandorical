package justfatlard.pandorical.push;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import justfatlard.pandorical.api.PandoricalApi;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;

/**
 * Tells each player's richer ambience which structures they are inside, by id and by every tag
 * each is in, as {@code structure:minecraft:stronghold} and {@code structure:#minecraft:village}
 * set to 1: what a strand's {@code structure("...")} reads. Only the client knows where it stands,
 * and only the server knows what was built there.
 */
public final class StructurePresence {
	private StructurePresence() {}

	private static final int EVERY = 40;
	private static final Map<UUID, Set<String>> told = new HashMap<>();

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % EVERY != 0) return;
			for (ServerPlayer player : server.getPlayerList().getPlayers()) tell(player);
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> told.remove(handler.getPlayer().getUUID()));
	}

	private static void tell(ServerPlayer player) {
		Set<String> inside = new HashSet<>();
		var structures = player.level().structureManager();
		var registry = player.level().registryAccess().lookupOrThrow(Registries.STRUCTURE);
		for (var structure : structures.getAllStructuresAt(player.blockPosition()).keySet()) {
			var start = structures.getStructureAt(player.blockPosition(), structure);
			if (start == null || start.getPieces().isEmpty()) continue;
			var holder = registry.wrapAsHolder(structure);
			holder.unwrapKey().ifPresent(key -> inside.add("structure:" + key.identifier()));
			holder.tags().forEach(tag -> inside.add("structure:#" + tag.location()));
		}
		Set<String> was = told.getOrDefault(player.getUUID(), Set.of());
		if (was.equals(inside)) return;
		for (String name : was) if (!inside.contains(name)) PandoricalApi.setAmbience(player, name, 0.0F);
		for (String name : inside) if (!was.contains(name)) PandoricalApi.setAmbience(player, name, 1.0F);
		told.put(player.getUUID(), inside);
	}
}
