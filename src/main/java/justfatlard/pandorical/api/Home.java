package justfatlard.pandorical.api;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;
import java.util.UUID;
import justfatlard.pandorical.sail.WayHome;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Where to put somebody back: exactly where they stood and which way they faced. Saved with the
 * same field names PvP Dimensions, Learning Blocks and Minicraft already use for their own homes,
 * so a mod switching to this record reads what it saved before. New in 15.46.
 *
 * <p>A spot on a ship is that spot on her, wherever she has gone since: take somebody back with
 * {@link #lead}, which follows her, and not with the coordinates.
 *
 * @param aboard the ship whose deck it is, for one that is: the rest is where that spot was then. New in 15.64
 */
public record Home(ResourceKey<Level> dimension, double x, double y, double z, float yaw, float pitch, Optional<Aboard> aboard) {
	/** A spot on a ship, from where she is counted, with her heading taken out. */
	public record Aboard(UUID ship, Vec3 spot, float yaw) {
		static final Codec<Aboard> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			UUIDUtil.CODEC.fieldOf("ship").forGetter(Aboard::ship),
			Vec3.CODEC.fieldOf("spot").forGetter(Aboard::spot),
			Codec.FLOAT.fieldOf("yaw").forGetter(Aboard::yaw)
		).apply(instance, Aboard::new));
	}

	public static final Codec<Home> CODEC = RecordCodecBuilder.create(instance -> instance.group(
		Level.RESOURCE_KEY_CODEC.fieldOf("dimension").forGetter(Home::dimension),
		Codec.DOUBLE.fieldOf("x").forGetter(Home::x),
		Codec.DOUBLE.fieldOf("y").forGetter(Home::y),
		Codec.DOUBLE.fieldOf("z").forGetter(Home::z),
		Codec.FLOAT.fieldOf("yaw").forGetter(Home::yaw),
		Codec.FLOAT.fieldOf("pitch").forGetter(Home::pitch),
		Aboard.CODEC.optionalFieldOf("aboard").forGetter(Home::aboard)
	).apply(instance, Home::new));

	public Home(ResourceKey<Level> dimension, double x, double y, double z, float yaw, float pitch) {
		this(dimension, x, y, z, yaw, pitch, Optional.empty());
	}

	public static Home of(ServerPlayer player) {
		return WayHome.of(player);
	}

	/**
	 * Takes this player back here, through any door that would keep them, onto the same spot aboard if it
	 * was a ship's deck. Somebody is held without weight until a deck that is still being read from disk is
	 * under them, and never dropped: with nothing left to stand on they are set down on the ground or water
	 * below, or at spawn. New in 15.64.
	 *
	 * @return the world they are now in, or null where something refused and they have not moved
	 */
	public @Nullable ServerLevel lead(ServerPlayer player) {
		return WayHome.lead(player, this);
	}

	public Vec3 position() {
		return new Vec3(x, y, z);
	}
}
