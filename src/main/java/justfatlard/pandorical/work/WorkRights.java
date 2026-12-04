package justfatlard.pandorical.work;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import justfatlard.pandorical.api.WorkRightsApi;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

public final class WorkRights implements WorkRightsApi {
	public static final WorkRights INSTANCE = new WorkRights();

	private final List<Rights> registered = new CopyOnWriteArrayList<>();

	private WorkRights() {}

	@Override
	public void register(Rights rights) {
		registered.add(rights);
	}

	@Override
	public boolean mayOpenContainer(ServerLevel level, @Nullable UUID owner, BlockPos pos, BlockState state, @Nullable BlockEntity blockEntity) {
		// Vanilla's own lock, a named key, keeps out every worker: vanilla's sorter skips it too.
		if (blockEntity instanceof BaseContainerBlockEntity container && container.isLocked()) return false;
		for (Rights rights : registered) if (rights.refusesOpening(level, owner, pos, state, blockEntity)) return false;
		return true;
	}

	@Override
	public boolean mayOpenDoor(ServerLevel level, @Nullable UUID owner, BlockPos pos, BlockState state) {
		for (Rights rights : registered) if (rights.refusesDoor(level, owner, pos, state)) return false;
		return true;
	}

	@Override
	public boolean mayBreak(ServerLevel level, @Nullable UUID owner, BlockPos pos, BlockState state) {
		for (Rights rights : registered) if (rights.refusesBreaking(level, owner, pos, state)) return false;
		return true;
	}
}
