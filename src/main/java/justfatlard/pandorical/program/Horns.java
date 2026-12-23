package justfatlard.pandorical.program;

import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Instrument;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.InstrumentComponent;

/**
 * Who hears a goat horn: only runners whose program has an {@code on horn}, so a horn costs nothing for
 * every other worker in earshot. A runner listens from when it takes up such a program until it drops it.
 */
public final class Horns {
	private Horns() {}

	/** Weakly, since a body that unloads takes its runner with it and tells nobody. Server thread only. */
	private static final Set<Runner> LISTENING = Collections.newSetFromMap(new WeakHashMap<>());

	static void listen(Runner runner) {
		LISTENING.add(runner);
	}

	static void deaf(Runner runner) {
		LISTENING.remove(runner);
	}

	/** A horn sounded: every listening body within the instrument's own range hears it, where the world is awake. */
	public static void blown(ServerPlayer blower, ItemStack horn) {
		InstrumentComponent component = horn.get(DataComponents.INSTRUMENT);
		if (component == null || LISTENING.isEmpty()) return;
		Holder<Instrument> instrument = component.instrument();
		String id = instrument.unwrapKey().map(key -> key.identifier().toString()).orElse(null);
		double range = instrument.value().range();
		LISTENING.removeIf(runner -> runner.body().isRemoved());
		for (Runner runner : List.copyOf(LISTENING)) {
			LivingEntity body = runner.body();
			// One standing where nothing ticks would keep the call and act on it whenever somebody next came near.
			if (body.level() instanceof ServerLevel level && level == blower.level() && body.distanceToSqr(blower) <= range * range
				&& level.isPositionEntityTicking(body.blockPosition())) runner.heard(blower, id);
		}
	}
}
