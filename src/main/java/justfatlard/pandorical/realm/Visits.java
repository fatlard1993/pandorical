package justfatlard.pandorical.realm;

import justfatlard.pandorical.Pandorical;
import justfatlard.pandorical.api.RealmApi;
import justfatlard.pandorical.api.VisitApi;
import justfatlard.pandorical.trip.SideTrips;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.Supplier;

public final class Visits implements VisitApi {
	public static final Visits INSTANCE = new Visits();

	private Visits() {}

	private final List<Keeper> keepers = new CopyOnWriteArrayList<>();
	private final List<Crossed> leftListeners = new CopyOnWriteArrayList<>();
	private final List<Crossed> enteredListeners = new CopyOnWriteArrayList<>();
	private final Set<Object> failed = ConcurrentHashMap.newKeySet();

	/** How deep in keepers' own crossings the server thread is. */
	private int doors;

	public static void register() {
		ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register(INSTANCE::changedLevel);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> INSTANCE.doors = 0);
		LeaveOffers.register();
	}

	@Override
	public void register(Keeper keeper) {
		keepers.add(Objects.requireNonNull(keeper, "keeper"));
	}

	@Override
	public @Nullable Keeper heldBy(ServerPlayer player) {
		Keeper outer = null;
		for (Keeper keeper : keepers) {
			if (!asked(keeper, () -> keeper.holds(player), false)) continue;
			if (!asked(keeper, () -> keeper.letsStepAside(player), false)) return keeper;
			if (outer == null) outer = keeper;
		}
		return outer;
	}

	/** Whether a keeper holding this player lets them step aside into another mod's world. */
	public boolean letsStepAside(ServerPlayer player) {
		for (Keeper keeper : keepers) {
			if (asked(keeper, () -> keeper.holds(player), false) && asked(keeper, () -> keeper.letsStepAside(player), false)) return true;
		}
		return false;
	}

	@Override
	public Result leave(ServerPlayer player, Reason why) {
		List<Keeper> inner = new ArrayList<>();
		List<Keeper> outer = new ArrayList<>();
		for (Keeper keeper : keepers) {
			if (!asked(keeper, () -> keeper.holds(player), false)) continue;
			(asked(keeper, () -> keeper.letsStepAside(player), false) ? outer : inner).add(keeper);
		}
		boolean away = SideTrips.INSTANCE.away(player);
		if (inner.isEmpty() && outer.isEmpty() && !away) return Result.NOT_HELD;
		if (player.isDeadOrDying()) return Result.DEAD;

		// Back from any side trip first, with the pack the world they stepped out of lent them.
		if (away) {
			SideTrips.INSTANCE.callBack(player);
			if (SideTrips.INSTANCE.away(player)) {
				Pandorical.LOGGER.warn("A side trip host did not send {} back; their visit is left standing", player.getName().getString());
				return Result.REFUSED;
			}
		}
		inner.addAll(outer);
		for (Keeper keeper : inner) {
			if (!asked(keeper, () -> keeper.holds(player), false)) continue;
			boolean went;
			try {
				went = keeper.leave(player, why);
			} catch (RuntimeException e) {
				Pandorical.LOGGER.error("Keeper {} failed to take {} out", keeper.id(), player.getName().getString(), e);
				return Result.REFUSED;
			}
			if (!went) return Result.REFUSED;
			if (asked(keeper, () -> keeper.holds(player), false)) {
				if (failed.add(keeper.id())) Pandorical.LOGGER.warn("Keeper {} said {} left but still holds them: a keeper's leave must be done before it returns",
					keeper.id(), player.getName().getString());
				return Result.REFUSED;
			}
		}
		return Result.LEFT;
	}

	/** Whether every keeper holding this player would let them go for this reason; false where none holds them. */
	public boolean mayLeave(ServerPlayer player, Reason why) {
		boolean held = false;
		for (Keeper keeper : keepers) {
			if (!asked(keeper, () -> keeper.holds(player), false)) continue;
			held = true;
			if (!asked(keeper, () -> keeper.mayLeave(player, why), false)) return false;
		}
		return held;
	}

	@Override
	public boolean offerLeave(ServerPlayer player, @Nullable Component asker, Component destination, Consumer<ServerPlayer> afterLeaving) {
		Objects.requireNonNull(destination, "destination");
		Objects.requireNonNull(afterLeaving, "afterLeaving");
		if (player.hasDisconnected() || player.isDeadOrDying() || !mayLeave(player, Reason.PLAYER)) return false;
		LeaveOffers.offer(player, realmName(player), asker, destination, afterLeaving);
		return true;
	}

	/**
	 * Whether a teleport the guard refused, to {@code to}, would take this player out of a doors-only
	 * realm they can leave by its own way, so they are asked rather than refused. Not where it ends in
	 * another doors-only realm: out of one and refused at the next, they would have left for nothing.
	 */
	public boolean offersLeave(ServerPlayer player, ServerLevel to) {
		RealmApi.Realm leaving = Realms.INSTANCE.of(player.level().dimension());
		if (leaving == null || !leaving.has(RealmApi.Trait.DOORS_ONLY)) return false;
		RealmApi.Realm entering = Realms.INSTANCE.of(to.dimension());
		if (entering == leaving) return false;
		if (entering != null && entering.has(RealmApi.Trait.DOORS_ONLY)
				&& keepers.stream().noneMatch(keeper -> asked(keeper, () -> keeper.mayCross(player, to), false))) return false;
		return heldBy(player) != null && mayLeave(player, Reason.PLAYER);
	}

	/** The realm this player is in, for saying what they would leave. */
	public Component realmName(ServerPlayer player) {
		RealmApi.Realm realm = Realms.INSTANCE.of(player.level().dimension());
		return realm != null ? realm.name() : Component.literal("your visit");
	}

	@Override
	public <T> T throughDoor(Supplier<T> trip) {
		doors++;
		try {
			return trip.get();
		} finally {
			doors--;
		}
	}

	@Override
	public @Nullable Component teleportRefusal(ServerPlayer player, ServerLevel to, Vec3 at) {
		if (doors > 0) return null;
		ResourceKey<Level> from = player.level().dimension();
		if (from.equals(to.dimension())) return null;
		RealmApi.Realm leaving = Realms.INSTANCE.of(from);
		RealmApi.Realm entering = Realms.INSTANCE.of(to.dimension());
		if (leaving == entering) return null;

		for (Keeper keeper : keepers) {
			Component no = asked(keeper, () -> keeper.refuseTeleport(player, to, at), null);
			if (no != null) return no;
		}

		RealmApi.Realm closed = leaving != null && leaving.has(RealmApi.Trait.DOORS_ONLY) ? leaving
			: entering != null && entering.has(RealmApi.Trait.DOORS_ONLY) ? entering : null;
		if (closed == null) return null;
		for (Keeper keeper : keepers) {
			if (asked(keeper, () -> keeper.mayCross(player, to), false)) return null;
		}
		return Component.empty().append(closed.name()).append(" is entered and left by its own way, not by teleport");
	}

	@Override
	public void onLeftRealm(Crossed listener) {
		leftListeners.add(Objects.requireNonNull(listener, "listener"));
	}

	@Override
	public void onEnteredRealm(Crossed listener) {
		enteredListeners.add(Objects.requireNonNull(listener, "listener"));
	}

	/**
	 * Told on the tick after, never here. This fires from the middle of {@code ServerPlayer.teleport},
	 * which finishes by sending along every spectator of the player still in the level just left.
	 * A listener turning the player round from in here puts them back in that level before that runs,
	 * the tail of the outer teleport sends them again, and this fires again with no stack ever
	 * unwinding: a StackOverflowError that took a server down on 2026-09-17. Queued with
	 * {@code schedule}, never {@code execute}, which on the server thread runs on the spot. The player
	 * is looked up afresh, because they may have logged out or died in between.
	 */
	private void changedLevel(ServerPlayer player, ServerLevel from, ServerLevel to) {
		RealmApi.Realm left = Realms.INSTANCE.of(from.dimension());
		RealmApi.Realm entered = Realms.INSTANCE.of(to.dimension());
		if (left == entered) return;
		// The game carries a fall across worlds, to be paid for on the first ground touched there.
		player.resetFallDistance();
		if (leftListeners.isEmpty() && enteredListeners.isEmpty()) return;
		MinecraftServer server = to.getServer();
		UUID id = player.getUUID();
		ResourceKey<Level> fromKey = from.dimension();
		ResourceKey<Level> toKey = to.dimension();
		server.schedule(new TickTask(server.getTickCount(), () -> {
			ServerPlayer now = server.getPlayerList().getPlayer(id);
			if (now == null) return;
			if (left != null) tell(leftListeners, now, left, fromKey, toKey);
			if (entered != null) tell(enteredListeners, now, entered, fromKey, toKey);
		}));
	}

	private void tell(List<Crossed> listeners, ServerPlayer player, RealmApi.Realm realm, ResourceKey<Level> from, ResourceKey<Level> to) {
		for (Crossed listener : listeners) {
			try {
				listener.crossed(player, realm, from, to);
			} catch (RuntimeException e) {
				Pandorical.LOGGER.error("A realm crossing listener failed on {}", player.getName().getString(), e);
			}
		}
	}

	/** One that throws is logged once and counted as {@code otherwise}. */
	private <T> T asked(Keeper keeper, Supplier<T> question, T otherwise) {
		try {
			return question.get();
		} catch (RuntimeException e) {
			if (failed.add(keeper)) Pandorical.LOGGER.error("Keeper {} failed; it is skipped wherever it fails", keeper.id(), e);
			return otherwise;
		}
	}
}
