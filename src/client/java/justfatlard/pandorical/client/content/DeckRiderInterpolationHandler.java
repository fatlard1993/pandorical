package justfatlard.pandorical.client.content;

import justfatlard.pandorical.client.structure.StructureDecks;
import justfatlard.pandorical.client.structure.StructureManager;
import justfatlard.pandorical.client.structure.StructureManager.ClientStructure;
import justfatlard.pandorical.client.structure.StructureManager.StructurePoseSnapshot;
import justfatlard.pandorical.protocol.StandsOnStructureS2C;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.core.PositionAndRotation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InterpolationHandler;
import net.minecraft.world.entity.InterpolationTracker;
import net.minecraft.world.entity.PositionPath;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Anyone else standing on a walkable deck - another player, a mob - drawn on the deck as this
 * client draws it. Each position the server sends is taken into the deck's frame at the pose it was
 * measured against, blended there, and carried with the deck between updates, so between updates
 * they move exactly as the deck under them is drawn moving: their legs, worked out from how far
 * they moved ({@link StructureDecks#deckStep}), stay still unless they cross it. Off a deck, or
 * seated where a vehicle places them, the vanilla handler does everything.
 *
 * <p>A player says where they stand measured against the deck as their own client drew it, which
 * reaches here a round trip of theirs later, plus up to a tracker interval waiting on the server.
 * Both clients draw a deck by the same rule, so that delay is the whole gap: placed in the world
 * as sent, a rider falls behind the deck by its speed times their ping. So their client says where
 * on the deck they stand ({@link StandsOnStructureS2C}), and that is where they are drawn. For one
 * whose client does not say, theirs is taken into the deck's frame at the pose drawn that long
 * ago, by the ping the server last measured: near enough on a slow deck, and off the stern of a
 * fast one when that ping is out of date.
 *
 * <p>Anything else is where the server put it, carrying it with the deck as its owning mod does,
 * and the server sends a structure's pose in the same pass as the positions of what stands on it,
 * pose first ({@code StructureRegistry.flushPoses}), so its position belongs with the newest pose
 * received. Drawn by vanilla's own interpolation instead, it moved on its own schedule, a tracker
 * interval of steps played out against a deck blended every tick, and every tick the two parted
 * the difference was read as walking. A mob the server is not carrying sends no updates while the
 * deck moves on under it; one heard nothing of for longer than its updates come is let go to
 * where the server last had it.
 */
public final class DeckRiderInterpolationHandler implements InterpolationHandler {
	private static final int TICKS = StructureManager.INTERPOLATION_TICKS;

	/** The server sends a player's position every other tick; half that, on average, is waiting. */
	private static final int RELAY_TICKS = 1;

	private final Entity entity;
	private final InterpolationHandler vanilla;
	/** Whether its position is its own client's, measured against the deck it drew, rather than the server's. */
	private final boolean player;
	/** Ticks without an update after which a mob the deck has moved on under is not being carried. */
	private final int carriedTicks;

	private @Nullable ClientStructure deck;
	/** In the deck's frame. */
	private Vec3 from = Vec3.ZERO;
	private Vec3 to = Vec3.ZERO;
	private float fromYaw;
	private float toYaw;
	private float fromPitch;
	private float toPitch;
	private int ticks = TICKS;
	/** Where the server last had it, in the world, the deck's pose then, and ticks since. */
	private Vec3 heard = Vec3.ZERO;
	private @Nullable StructurePoseSnapshot heardAt;
	private int sinceHeard;

	public DeckRiderInterpolationHandler(Entity entity, InterpolationHandler vanilla) {
		this.entity = entity;
		this.vanilla = vanilla;
		this.player = entity instanceof Player;
		this.carriedTicks = 2 * Math.max(1, entity.getType().updateInterval()) + TICKS;
	}

	@Override
	public InterpolationTracker interpolationTracker() {
		return vanilla.interpolationTracker();
	}

	@Override
	public @Nullable PositionAndRotation target() {
		if (deck == null) return vanilla.target();
		return PositionAndRotation.of(StructureDecks.toWorld(to, deck.thisTick()), toYaw, toPitch);
	}

	@Override
	public boolean interpolateTo(@Nullable PositionPath path, float yaw, float pitch, boolean withRotation) {
		ClientStructure aboard = null;
		int lag = 0;
		StandsOnStructureS2C said = player && !entity.isPassenger() ? StructureDecks.saidStanding(entity) : null;
		if (said != null) {
			lag = lagTicks();
			aboard = StructureManager.byId().get(said.structureId());
			if (aboard != null && (!aboard.visible || !aboard.walkable)) aboard = null;
		} else if (path != null && !entity.isPassenger()) {
			lag = player ? lagTicks() : 0;
			int ago = lag;
			aboard = StructureDecks.deckUnder(path.endPosition(), entity.getBbWidth() / 2,
				structure -> measuredAgainst(structure, ago), deck);
		} else if (path == null) {
			aboard = deck;
		}

		if (aboard == null) {
			deck = null;
			ticks = TICKS;
			return vanilla.interpolateTo(path, yaw, pitch, withRotation);
		}
		if (deck == null) vanilla.cancel();

		StructurePoseSnapshot now = aboard.thisTick();
		StructurePoseSnapshot then = measuredAgainst(aboard, lag);
		float turn = Mth.wrapDegrees(now.yaw() - then.yaw());

		from = StructureDecks.toLocal(entity.position(), now);
		fromYaw = entity.getYRot();
		fromPitch = entity.getXRot();
		if (path != null) {
			to = said != null ? new Vec3(said.x(), said.y(), said.z()) : StructureDecks.toLocal(path.endPosition(), then);
			heard = path.endPosition();
			heardAt = aboard.newest();
			sinceHeard = 0;
		}
		toYaw = withRotation ? yaw + turn : fromYaw;
		toPitch = withRotation ? pitch : fromPitch;
		deck = aboard;
		ticks = 0;
		return true;
	}

	@Override
	public void interpolate() {
		if (deck == null) {
			vanilla.interpolate();
			return;
		}
		if (!deck.visible || !deck.walkable || !StructureManager.getActive().contains(deck)) {
			deck = null;
			ticks = TICKS;
			return;
		}
		if (!player && ++sinceHeard > carriedTicks && !deck.newest().equals(heardAt)) {
			// The deck sailed on and the server never moved it: it is not being carried.
			deck = null;
			ticks = TICKS;
			vanilla.interpolateTo(PositionPath.of(heard), entity.getYRot(), entity.getXRot(), false);
			vanilla.interpolate();
			return;
		}

		boolean blending = ticks < TICKS;
		if (blending) ticks++;
		float t = ticks / (float) TICKS;
		entity.setPos(StructureDecks.toWorld(from.lerp(to, t), deck.thisTick()));
		if (blending) {
			entity.setYRot(Mth.rotLerp(t, fromYaw, toYaw));
			entity.setXRot(Mth.lerp(t, fromPitch, toPitch));
		}
	}

	@Override
	public void applyPredictedMovement(Vec3 movement) {
		if (deck == null) vanilla.applyPredictedMovement(movement);
	}

	@Override
	public boolean hasActiveInterpolation() {
		return deck != null ? ticks < TICKS : vanilla.hasActiveInterpolation();
	}

	@Override
	public void cancel() {
		deck = null;
		ticks = TICKS;
		vanilla.cancel();
	}

	/**
	 * The pose of this deck that a position just received was measured against: for a player, the
	 * one drawn their lag ago; for anything the server moves, the newest the server sent.
	 */
	private StructurePoseSnapshot measuredAgainst(ClientStructure structure, int lag) {
		return player ? structure.drawnAgo(lag) : structure.newest();
	}

	/** How many ticks behind this client's drawn deck the rider's reported position is. */
	private int lagTicks() {
		ClientPacketListener connection = Minecraft.getInstance().getConnection();
		PlayerInfo info = connection == null ? null : connection.getPlayerInfo(entity.getUUID());
		int ping = info == null ? 0 : Math.max(0, info.getLatency());
		return Math.round(ping / 50.0f) + RELAY_TICKS;
	}
}
