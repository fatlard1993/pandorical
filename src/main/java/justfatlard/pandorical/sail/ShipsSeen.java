package justfatlard.pandorical.sail;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import justfatlard.pandorical.Pandorical;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Where each ship somebody has a way back to was last seen, so the right ground is loaded to find her in. */
final class ShipsSeen extends SavedData {
	/** Kept for this many ships, the longest unseen forgotten first: her people are then led to where they left. */
	private static final int KEPT = 512;

	/** @param afloat false once she is no more: this is then only a spot in the world */
	record Seen(UUID ship, ResourceKey<Level> dimension, Vec3 at, float yaw, boolean afloat) {
		static final Codec<Seen> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			UUIDUtil.CODEC.fieldOf("ship").forGetter(Seen::ship),
			Level.RESOURCE_KEY_CODEC.fieldOf("dimension").forGetter(Seen::dimension),
			Vec3.CODEC.fieldOf("at").forGetter(Seen::at),
			Codec.FLOAT.fieldOf("yaw").forGetter(Seen::yaw),
			Codec.BOOL.fieldOf("afloat").forGetter(Seen::afloat)
		).apply(instance, Seen::new));
	}

	private static final SavedDataType<ShipsSeen> TYPE = new SavedDataType<>(
		Identifier.fromNamespaceAndPath(Pandorical.MOD_ID, "ships_seen"), ShipsSeen::new,
		Seen.CODEC.listOf().xmap(ShipsSeen::new, seen -> List.copyOf(seen.ships.values())), DataFixTypes.LEVEL);

	private final Map<UUID, Seen> ships = new LinkedHashMap<>();

	private ShipsSeen() {}

	private ShipsSeen(List<Seen> ships) {
		for (Seen seen : ships) this.ships.put(seen.ship(), seen);
	}

	static ShipsSeen of(MinecraftServer server) {
		return server.overworld().getDataStorage().computeIfAbsent(TYPE);
	}

	@Nullable Seen last(UUID ship) {
		return this.ships.get(ship);
	}

	List<UUID> afloat() {
		return this.ships.values().stream().filter(Seen::afloat).map(Seen::ship).toList();
	}

	void see(Entity ship, boolean afloat) {
		this.ships.remove(ship.getUUID());
		this.ships.put(ship.getUUID(), new Seen(ship.getUUID(), ship.level().dimension(), ship.position(), ship.getYRot(), afloat));
		while (this.ships.size() > KEPT) this.ships.remove(this.ships.keySet().iterator().next());
		this.setDirty();
	}
}
