package justfatlard.pandorical.api;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * What a worker (a golem, an NPC) may open or break: what its owner may, by the owner's id, with no
 * operator's pass, so a worker is never a key to every chest on the server. A worker nobody owns
 * opens only what is open to everyone and breaks nothing anyone has locked.
 *
 * <p>Vanilla's own lock, a container named to a key, keeps every worker out. Mods that lock things
 * their own way register a {@link Rights}; every one registered must allow.
 */
public interface WorkRightsApi {

	interface Rights {
		default boolean refusesOpening(ServerLevel level, @Nullable UUID owner, BlockPos pos, BlockState state,
				@Nullable BlockEntity blockEntity) {
			return false;
		}

		default boolean refusesDoor(ServerLevel level, @Nullable UUID owner, BlockPos pos, BlockState state) {
			return false;
		}

		default boolean refusesBreaking(ServerLevel level, @Nullable UUID owner, BlockPos pos, BlockState state) {
			return false;
		}
	}

	/** Call once, at init. */
	void register(Rights rights);

	boolean mayOpenContainer(ServerLevel level, @Nullable UUID owner, BlockPos pos, BlockState state, @Nullable BlockEntity blockEntity);

	boolean mayOpenDoor(ServerLevel level, @Nullable UUID owner, BlockPos pos, BlockState state);

	boolean mayBreak(ServerLevel level, @Nullable UUID owner, BlockPos pos, BlockState state);
}
