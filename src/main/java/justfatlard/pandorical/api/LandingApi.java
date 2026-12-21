package justfatlard.pandorical.api;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * Where a teleport actually puts somebody down: near where it was asked for, on ground that holds
 * them, and not inside anybody. Each arrival is put down before the next one asks, so a crowd sent
 * to one spot stands side by side rather than in a pile.
 *
 * <pre>{@code
 * LandingApi.Spot spot = PandoricalApi.landing().near(player, level, x, y, z);
 * player.teleportTo(level, spot.at().x, spot.at().y, spot.at().z, Set.of(), yaw, pitch, true);
 * }</pre>
 */
public interface LandingApi {
	/**
	 * Where the trip ends. {@code found} is false when nothing nearby would do and {@code at} is
	 * the asked-for spot after all: somewhere bad beats stranded.
	 */
	record Spot(Vec3 at, boolean found) {}

	/** The asked-for spot when it works, else the nearest one that does, a few blocks out at most. */
	Spot near(ServerPlayer player, ServerLevel level, double x, double y, double z);
}
