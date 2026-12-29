package justfatlard.pandorical.sail;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import justfatlard.pandorical.Pandorical;
import justfatlard.pandorical.api.Home;
import justfatlard.pandorical.api.LandingApi;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.structure.StructureRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The way back to a {@link Home}. The spot they left from, where it still holds them; else the
 * nearest ground to it. The deck of a ship under sail is no block of the world's: she is read from
 * disk some while after her deck is stood on, and until then there is only the fall. She may have
 * sailed on besides. So a spot on her is kept as a spot on her; whoever comes back to it is held
 * there, without weight, until she is under them; and where she never comes, set down on the ground
 * or water below, or at spawn over the void.
 */
public final class WayHome {
	private WayHome() {}

	/** How long somebody is held for a ship that may have sailed, once what stands about there has been read from disk. */
	private static final int WAIT = 200;
	/** How long they are held for that to be read at all. */
	private static final int NEVER_READ = 1200;
	/** How far from where a ship is counted her deck may reach. */
	private static final double LONGEST_SHIP = 96;
	/** How often somebody held is brought along with a ship that is moving. */
	private static final int KEEP_UP = 5;
	/** How long the server has had her before a player's own game is trusted to have her too. */
	private static final int SETTLED = 40;
	/** How long after they are let go a fall through her is still caught. */
	private static final int WATCHED = 100;

	/** What somebody held is waiting for, so one who quits meanwhile is held again when they are back and never left weightless. */
	private static final AttachmentType<Home> WAITING = AttachmentRegistry.<Home>builder()
		.persistent(Home.CODEC)
		.buildAndRegister(Identifier.fromNamespaceAndPath(Pandorical.MOD_ID, "way_home"));

	private static final class Held {
		Vec3 at;
		final Home.@Nullable Aboard aboard;
		int held, waited, there, since = -1;

		Held(Vec3 at, Home.@Nullable Aboard aboard) {
			this.at = at;
			this.aboard = aboard;
		}
	}

	private static final Map<UUID, Held> HELD = new HashMap<>();

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(WayHome::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> HELD.clear());
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (!(entity instanceof ServerPlayer player) || HELD.containsKey(player.getUUID())) return;
			Home home = player.getAttached(WAITING);
			if (home != null) HELD.put(player.getUUID(), new Held(player.position(), home.aboard().orElse(null)));
		});
		// Stopped with her still about, she is written down before the world is saved.
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			ShipsSeen seen = ShipsSeen.of(server);
			for (UUID id : seen.afloat()) {
				Entity ship = find(server, id);
				if (ship != null) seen.see(ship, true);
			}
		});
		// The last anybody sees of a ship, which is where she will be found again.
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof LivingEntity) return;
			ShipsSeen seen = ShipsSeen.of(level.getServer());
			if (seen.last(entity.getUUID()) == null) return;
			Entity.RemovalReason why = entity.getRemovalReason();
			seen.see(entity, why == null || why.shouldSave());
		});
	}

	/** Where this player is standing, to be led back to. */
	public static Home of(ServerPlayer player) {
		ServerLevel level = player.level();
		// One who is seated is written down on what their seat stands on.
		Vec3 at = player.getVehicle() == null ? player.position()
			: new Vec3(player.getX(), Math.max(player.getY(), player.getVehicle().getY()), player.getZ());
		Entity ship = shipUnder(level, at);
		if (ship == null) return new Home(level.dimension(), at.x, at.y, at.z, player.getYRot(), player.getXRot());
		ShipsSeen.of(level.getServer()).see(ship, true);
		return new Home(level.dimension(), at.x, at.y, at.z, player.getYRot(), player.getXRot(),
			java.util.Optional.of(new Home.Aboard(ship.getUUID(),
				at.subtract(ship.position()).yRot((float) Math.toRadians(ship.getYRot())), player.getYRot() - ship.getYRot())));
	}

	/** This home as things stand: a spot on a ship is wherever she is now, or was last seen. */
	private static Home now(MinecraftServer server, Home home) {
		Home.Aboard aboard = home.aboard().orElse(null);
		if (aboard == null) return home;
		Entity ship = find(server, aboard.ship());
		if (ship != null) return at(home, ship.level().dimension(), on(ship.position(), ship.getYRot(), aboard), ship.getYRot() + aboard.yaw(), true);
		ShipsSeen.Seen seen = ShipsSeen.of(server).last(aboard.ship());
		if (seen == null) return home;
		return at(home, seen.dimension(), on(seen.at(), seen.yaw(), aboard), seen.yaw() + aboard.yaw(), seen.afloat());
	}

	private static Home at(Home home, net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dimension, Vec3 at, float yaw, boolean afloat) {
		return new Home(dimension, at.x, at.y, at.z, yaw, home.pitch(), afloat ? home.aboard() : java.util.Optional.empty());
	}

	/** Where this spot on her is in the world, with her standing here on this heading. */
	private static Vec3 on(Vec3 ship, float yaw, Home.Aboard aboard) {
		return ship.add(aboard.spot().yRot((float) -Math.toRadians(yaw)));
	}

	private static @Nullable Entity find(MinecraftServer server, UUID ship) {
		for (ServerLevel level : server.getAllLevels()) {
			Entity found = level.getEntity(ship);
			if (found != null && !found.isRemoved()) return found;
		}
		return null;
	}

	/** The ship whose deck is under this spot, moored or under sail: at sea, the one that, left out of the asking, leaves no deck there. */
	private static @Nullable Entity shipUnder(ServerLevel level, Vec3 at) {
		if (!deckUnder(level, at)) return Sailing.INSTANCE.mooredUnder(level, at);
		for (Entity entity : level.getEntities((Entity) null, new AABB(at, at).inflate(LONGEST_SHIP), e -> !(e instanceof LivingEntity) && e.getVehicle() == null)) {
			if (StructureRegistry.INSTANCE.collisions(level, entity, under(at)).isEmpty()) return entity;
		}
		return null;
	}

	/** Whether a ship's deck, or any structure that can be walked on, is just under this spot. */
	private static boolean deckUnder(ServerLevel level, Vec3 at) {
		return !StructureRegistry.INSTANCE.collisions(level, null, under(at)).isEmpty();
	}

	/** A ship put away while sailing docks as she goes, so she may come back from disk as blocks. Somebody without weight is never on the ground. */
	private static boolean blocksUnder(ServerLevel level, ServerPlayer player) {
		return level.getBlockCollisions(player, under(player.position())).iterator().hasNext();
	}

	private static AABB under(Vec3 at) {
		return new AABB(at.x - 0.3, at.y - 1.5, at.z - 0.3, at.x + 0.3, at.y + 0.1, at.z + 0.3);
	}

	/** Sets the player down at this home; the world they were sent to, or null where something refused the way. */
	public static @Nullable ServerLevel lead(ServerPlayer player, Home left) {
		MinecraftServer server = player.level().getServer();
		Home home = now(server, left);
		ServerLevel level = server.getLevel(home.dimension());
		if (level == null) {
			toSpawn(player);
			return player.level() == server.overworld() ? server.overworld() : null;
		}
		Vec3 spot = home.position();
		boolean aboard = home.aboard().isPresent();
		LandingApi.Spot by = PandoricalApi.landing().near(player, level, spot.x, spot.y, spot.z);
		boolean firm = level.getFluidState(BlockPos.containing(spot)).is(FluidTags.WATER) || by.found() && (!aboard || by.at().equals(spot));
		go(player, level, firm && by.found() ? by.at() : spot, home.yaw(), home.pitch());
		if (player.level() != level) return null;
		if (!firm) hold(player, home, new Held(spot, home.aboard().orElse(null)));
		return level;
	}

	private static void hold(ServerPlayer player, Home home, Held held) {
		HELD.put(player.getUUID(), held);
		player.setAttached(WAITING, home);
		player.setNoGravity(true);
		player.setDeltaMovement(Vec3.ZERO);
		player.resetFallDistance();
	}

	private static void letGo(ServerPlayer player) {
		player.removeAttached(WAITING);
		player.setNoGravity(false);
		player.resetFallDistance();
	}

	private static void tick(MinecraftServer server) {
		for (Iterator<Map.Entry<UUID, Held>> all = HELD.entrySet().iterator(); all.hasNext();) {
			Map.Entry<UUID, Held> entry = all.next();
			ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
			Held held = entry.getValue();
			// Quit: the attachment has them held again when they are back.
			if (player == null) {
				all.remove();
				continue;
			}
			ServerLevel level = player.level();
			// Dead, sat or lain down, gone somewhere else entirely, or able to fly: asked here and not on the way in,
			// since a dream or a workshop lends a flight that is handed back only once they are home.
			if (!player.isAlive() || player.isPassenger() || player.isSleeping() || player.getAbilities().mayfly || player.position().distanceTo(held.at) > 64) {
				letGo(player);
				all.remove();
				continue;
			}
			if (held.since >= 0) {
				if (++held.since > WATCHED) {
					all.remove();
				} else if (player.getY() < held.at.y - 2 && !player.onGround() && !deckUnder(level, player.position())) {
					// Their own game did not have her deck yet after all.
					Entity ship = held.aboard == null ? null : level.getEntity(held.aboard.ship());
					Held again = new Held(ship == null ? held.at : on(ship.position(), ship.getYRot(), held.aboard), held.aboard);
					go(player, level, again.at, player.getYRot(), player.getXRot());
					entry.setValue(again);
					player.setAttached(WAITING, new Home(level.dimension(), again.at.x, again.at.y, again.at.z, player.getYRot(), player.getXRot(), java.util.Optional.ofNullable(held.aboard)));
					player.setNoGravity(true);
					player.setDeltaMovement(Vec3.ZERO);
					player.resetFallDistance();
				}
				continue;
			}
			player.resetFallDistance();
			Entity ship = held.aboard == null ? null : level.getEntity(held.aboard.ship());
			if (ship != null) {
				held.at = on(ship.position(), ship.getYRot(), held.aboard);
				if (!deckUnder(level, player.position()) && held.held % KEEP_UP == 0 && player.position().distanceTo(held.at) > 0.5) {
					go(player, level, held.at, player.getYRot(), player.getXRot());
				}
			}
			held.held++;
			if (level.areEntitiesLoaded(ChunkPos.pack(BlockPos.containing(held.at)))) held.waited++;
			held.there = deckUnder(level, player.position()) || blocksUnder(level, player) ? held.there + 1 : 0;
			if (held.there >= SETTLED) {
				letGo(player);
				held.since = 0;
			} else if ((held.waited >= WAIT || held.held >= NEVER_READ) && held.there == 0) {
				all.remove();
				letGo(player);
				ashore(player, level, held.at);
			}
		}
	}

	/** No ship came: the nearest ground, else the ground or water straight below, else spawn. */
	private static void ashore(ServerPlayer player, ServerLevel level, Vec3 spot) {
		Vec3 ground = below(player, level, spot);
		if (ground != null) {
			go(player, level, ground, player.getYRot(), player.getXRot());
			return;
		}
		toSpawn(player);
		player.sendSystemMessage(Component.translatableWithFallback("pandorical.way_home.gone",
			"There is nothing left to stand on where you were, so you are back at spawn."));
	}

	private static @Nullable Vec3 below(ServerPlayer player, ServerLevel level, Vec3 spot) {
		LandingApi.Spot by = PandoricalApi.landing().near(player, level, spot.x, spot.y, spot.z);
		if (by.found()) return by.at();
		BlockPos.MutableBlockPos at = BlockPos.containing(spot).mutable();
		for (; at.getY() >= level.getMinY(); at.move(0, -1, 0)) {
			if (level.getFluidState(at).is(FluidTags.WATER)) return new Vec3(spot.x, at.getY(), spot.z);
			BlockState state = level.getBlockState(at);
			if (!state.getFluidState().isEmpty()) return null;
			if (state.getCollisionShape(level, at).isEmpty()) continue;
			LandingApi.Spot under = PandoricalApi.landing().near(player, level, spot.x, at.getY() + 1, spot.z);
			return under.found() ? under.at() : null;
		}
		return null;
	}

	/** The one place that always exists. */
	private static void toSpawn(ServerPlayer player) {
		ServerLevel level = player.level().getServer().overworld();
		go(player, level, Vec3.atBottomCenterOf(level.getRespawnData().pos()), 0, 0);
	}

	private static void go(ServerPlayer player, ServerLevel level, Vec3 at, float yaw, float pitch) {
		PandoricalApi.visits().throughDoor(() -> player.teleportTo(level, at.x, at.y, at.z, Set.<Relative>of(), yaw, pitch, true));
	}
}
