package justfatlard.pandorical.client.renderer;

import justfatlard.pandorical.Pandorical;
import justfatlard.pandorical.api.NotUnderstood;
import justfatlard.pandorical.client.contextmodel.ContextModels;
import justfatlard.pandorical.client.ClientNotices;
import justfatlard.pandorical.protocol.ChestOverlayS2C;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.resources.model.sprite.SpriteId;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.state.properties.ChestType;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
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
	/** The same for blocks that are no chest. */
	private static final Map<Identifier, Map<Long, Identifier>> looks = new ConcurrentHashMap<>();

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
			take(level, overlays, world, null, payload.positions());
			take(level, looks, world, null, payload.positions());
			return;
		}

		Identifier texture = Identifier.tryParse(payload.texture());
		if (texture == null) {
			Pandorical.LOGGER.warn("Ignoring chest overlay with invalid texture id '{}'", payload.texture());
			return;
		}

		// A chest's mark and a block's look are kept apart, so one mod's mark on a loot barrel does not
		// wipe off another's paint.
		Map<Identifier, Map<Long, Identifier>> kind = texture.getPath().startsWith("entity/") ? overlays : looks;
		if (payload.op() == ChestOverlayS2C.OP_REPLACE) take(level, kind, world, texture, payload.positions());
		if (payload.positions().length == 0) return;
		Map<Long, Identifier> here = kind.computeIfAbsent(world, k -> new ConcurrentHashMap<>());
		for (long packed : payload.positions()) {
			if (!texture.equals(here.put(packed, texture))) redraw(level, kind, packed);
		}
	}

	/** With a texture, everything that wears it but these; without, whatever these wear. */
	private static void take(ClientLevel level, Map<Identifier, Map<Long, Identifier>> kind, Identifier world, Identifier texture, long[] positions) {
		Map<Long, Identifier> here = kind.get(world);
		if (here == null) return;
		if (texture == null) {
			for (long packed : positions) if (here.remove(packed) != null) redraw(level, kind, packed);
		} else {
			Set<Long> stay = new HashSet<>();
			for (long packed : positions) stay.add(packed);
			for (Map.Entry<Long, Identifier> worn : here.entrySet()) {
				if (!texture.equals(worn.getValue()) || stay.contains(worn.getKey())) continue;
				here.remove(worn.getKey());
				redraw(level, kind, worn.getKey());
			}
		}
		if (here.isEmpty()) kind.remove(world);
	}

	/** A chest is drawn afresh every frame; any other block only when its part of the world is built again. */
	private static void redraw(ClientLevel level, Map<Identifier, Map<Long, Identifier>> kind, long packed) {
		if (kind != looks || !ContextModels.repaints(level.getBlockState(BlockPos.of(packed)))) return;
		level.setSectionDirtyWithNeighbors(SectionPos.blockToSectionCoord(BlockPos.getX(packed)),
			SectionPos.blockToSectionCoord(BlockPos.getY(packed)), SectionPos.blockToSectionCoord(BlockPos.getZ(packed)));
	}

	/** What the block at this position in the world the client is in wears, or null. */
	public static Identifier look(BlockPos pos) {
		return at(looks, pos);
	}

	/** The mark on the chest at this position in the world the client is in, or null. */
	public static Identifier get(BlockPos pos) {
		return at(overlays, pos);
	}

	private static Identifier at(Map<Identifier, Map<Long, Identifier>> kind, BlockPos pos) {
		if (kind.isEmpty()) return null;
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null) return null;
		Map<Long, Identifier> here = kind.get(level.dimension().identifier());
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
		looks.clear();
		sprites.clear();
	}
}
