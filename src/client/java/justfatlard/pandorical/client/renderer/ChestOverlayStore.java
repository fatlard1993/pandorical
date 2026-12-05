package justfatlard.pandorical.client.renderer;

import justfatlard.pandorical.Pandorical;
import justfatlard.pandorical.api.NotUnderstood;
import justfatlard.pandorical.client.ClientNotices;
import justfatlard.pandorical.protocol.ChestOverlayS2C;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.resources.model.sprite.SpriteId;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.state.properties.ChestType;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Read for every chest in view every frame. The positions the server sends carry no dimension: it
 * speaks of the world the player is in, so each is kept under the world this client was in when it
 * arrived, and drawn only there. Kept by bare position, a mark sent in the overworld was drawn on
 * whatever chest stood at the same place in the nether, and one sent in the nether followed the
 * player home. Packets are handled in order on the client's thread, after the respawn that changes
 * its world, so the world at handling is the world the server meant.
 */
@Environment(EnvType.CLIENT)
public final class ChestOverlayStore {
	private ChestOverlayStore() {}

	/** World, then packed position; never an empty world. */
	private static final Map<Identifier, Map<Long, Identifier>> overlays = new ConcurrentHashMap<>();

	public static void handle(ChestOverlayS2C payload) {
		if (payload.op() != ChestOverlayS2C.OP_REPLACE && payload.op() != ChestOverlayS2C.OP_ADD
				&& payload.op() != ChestOverlayS2C.OP_REMOVE) {
			// Treating an unknown op as "add" drew overlays the server never asked for.
			ClientNotices.report(NotUnderstood.CHEST_OP, String.valueOf(payload.op()));
			return;
		}
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null) {
			Pandorical.LOGGER.warn("Ignoring chest overlay sent with no world loaded");
			return;
		}
		Identifier world = level.dimension().identifier();

		if (payload.op() == ChestOverlayS2C.OP_REMOVE) {
			Map<Long, Identifier> here = overlays.get(world);
			if (here == null) return;
			for (long packed : payload.positions()) here.remove(packed);
			if (here.isEmpty()) overlays.remove(world);
			return;
		}

		Identifier texture = Identifier.tryParse(payload.texture());
		if (texture == null) {
			Pandorical.LOGGER.warn("Ignoring chest overlay with invalid texture id '{}'", payload.texture());
			return;
		}

		Map<Long, Identifier> here = overlays.computeIfAbsent(world, k -> new ConcurrentHashMap<>());
		if (payload.op() == ChestOverlayS2C.OP_REPLACE) {
			here.values().removeIf(texture::equals);
		}
		for (long packed : payload.positions()) here.put(packed, texture);
		if (here.isEmpty()) overlays.remove(world);
	}

	/** The mark on the chest at this position in the world the client is in, or null. */
	public static Identifier get(BlockPos pos) {
		if (overlays.isEmpty()) return null;
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null) return null;
		Map<Long, Identifier> here = overlays.get(level.dimension().identifier());
		return here == null ? null : here.get(pos.asLong());
	}

	/** Each overlay's sprites for a single chest and either half of a double one, made once. */
	private static final Map<Identifier, SpriteId[]> sprites = new ConcurrentHashMap<>();

	public static SpriteId sprite(Identifier base, ChestType type) {
		SpriteId[] made = sprites.computeIfAbsent(base, id -> new SpriteId[] {
			new SpriteId(Sheets.CHEST_SHEET, id),
			new SpriteId(Sheets.CHEST_SHEET, id.withSuffix("_left")),
			new SpriteId(Sheets.CHEST_SHEET, id.withSuffix("_right"))});
		return switch (type) {
			case LEFT -> made[1];
			case RIGHT -> made[2];
			default -> made[0];
		};
	}

	public static void clear() {
		overlays.clear();
		sprites.clear();
	}
}
