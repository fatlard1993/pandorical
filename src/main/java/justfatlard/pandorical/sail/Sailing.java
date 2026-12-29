package justfatlard.pandorical.sail;

import justfatlard.pandorical.api.SailingApi;
import justfatlard.pandorical.api.Worker;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

public final class Sailing implements SailingApi {
	public static final Sailing INSTANCE = new Sailing();

	private volatile @Nullable Provider provider;

	private Sailing() {}

	@Override
	public void provide(Provider provider) {
		this.provider = provider;
	}

	@Override
	public boolean available() {
		return this.provider != null;
	}

	@Override
	public boolean aboard(Worker worker, ServerPlayer player) {
		Provider ships = this.provider;
		return ships != null && ships.aboard(worker, player);
	}

	@Nullable Entity mooredUnder(ServerLevel level, Vec3 feet) {
		Provider ships = this.provider;
		return ships == null ? null : ships.mooredUnder(level, feet);
	}

	@Override
	public @Nullable Voyage setOut(Worker worker, String to, @Nullable ServerPlayer passenger, ItemStack fare) {
		Provider ships = this.provider;
		return ships == null ? null : ships.setOut(worker, to, passenger, fare);
	}
}
