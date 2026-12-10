package justfatlard.pandorical.api;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Where to put somebody back: exactly where they stood and which way they faced. Saved with the
 * same field names PvP Dimensions, Learning Blocks and Minicraft already use for their own homes,
 * so a mod switching to this record reads what it saved before. New in 15.46.
 */
public record Home(ResourceKey<Level> dimension, double x, double y, double z, float yaw, float pitch) {
	public static final Codec<Home> CODEC = RecordCodecBuilder.create(instance -> instance.group(
		Level.RESOURCE_KEY_CODEC.fieldOf("dimension").forGetter(Home::dimension),
		Codec.DOUBLE.fieldOf("x").forGetter(Home::x),
		Codec.DOUBLE.fieldOf("y").forGetter(Home::y),
		Codec.DOUBLE.fieldOf("z").forGetter(Home::z),
		Codec.FLOAT.fieldOf("yaw").forGetter(Home::yaw),
		Codec.FLOAT.fieldOf("pitch").forGetter(Home::pitch)
	).apply(instance, Home::new));

	public static Home of(ServerPlayer player) {
		return new Home(player.level().dimension(), player.getX(), player.getY(), player.getZ(),
			player.getYRot(), player.getXRot());
	}

	public Vec3 position() {
		return new Vec3(x, y, z);
	}
}
