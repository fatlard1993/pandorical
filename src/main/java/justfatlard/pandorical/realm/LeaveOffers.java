package justfatlard.pandorical.realm;

import justfatlard.pandorical.Pandorical;
import justfatlard.pandorical.api.RealmApi;
import justfatlard.pandorical.api.VisitApi;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.ClientboundShowDialogPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.dialog.ActionButton;
import net.minecraft.server.dialog.CommonButtonData;
import net.minecraft.server.dialog.CommonDialogData;
import net.minecraft.server.dialog.ConfirmationDialog;
import net.minecraft.server.dialog.DialogAction;
import net.minecraft.server.dialog.action.StaticAction;
import net.minecraft.server.dialog.body.PlainMessage;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Util;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.security.SecureRandom;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/**
 * The way out offered to a player whose teleport a visit stood in the way of: a vanilla confirmation
 * dialog, which every client draws, and the answer matched to the one offer this player has open.
 *
 * <p>The answer is the client's own upload, and any rich text with a custom click (a book, a styled
 * chat line) can send one, so it is believed only for the offer it names, from the player it was
 * shown to, in the world it was made in, within a minute: a forged, stale or replayed click does
 * nothing at all.
 */
public final class LeaveOffers {
	private static final String NAMESPACE = "pandorical";
	private static final String PREFIX = "leave/";
	private static final String CHOICE = "choice";
	private static final String LEAVE = "leave";
	private static final String STAY = "stay";
	/** How long an offer stands, in milliseconds. */
	static final long LIFETIME = 60_000;

	/** The clock offers are aged by; a test turns it forward rather than waiting a minute. */
	public static volatile LongSupplier clock = Util::getMillis;

	private static final SecureRandom TOKENS = new SecureRandom();

	private record Offer(Identifier id, ServerPlayer shownTo, ResourceKey<Level> where, long madeAt,
			Component realm, @Nullable Component asker, Component destination, Consumer<ServerPlayer> afterLeaving) {}

	private static final Map<UUID, Offer> PENDING = new ConcurrentHashMap<>();

	private LeaveOffers() {}

	static void register() {
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> PENDING.remove(handler.getPlayer().getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> PENDING.clear());
		// Somewhere else now: whatever they were asked about no longer stands where they are.
		ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((player, from, to) -> PENDING.remove(player.getUUID()));
	}

	/** Shows the offer, replacing any other; the same offer still open is left as it is rather than sent again. */
	static void offer(ServerPlayer player, Component realm, @Nullable Component asker, Component destination,
			Consumer<ServerPlayer> afterLeaving) {
		long now = clock.getAsLong();
		ResourceKey<Level> where = player.level().dimension();
		Offer open = PENDING.get(player.getUUID());
		// A player standing in a portal, or a mod trying every tick, would otherwise have the dialog
		// thrown at them again and again while they read it.
		if (open != null && open.shownTo() == player && open.where() == where && now - open.madeAt() < LIFETIME
				&& Objects.equals(open.asker(), asker) && open.destination().equals(destination)) return;

		Identifier id = Identifier.fromNamespaceAndPath(NAMESPACE, PREFIX + Long.toHexString(TOKENS.nextLong() & Long.MAX_VALUE));
		PENDING.put(player.getUUID(), new Offer(id, player, where, now, realm, asker, destination, afterLeaving));
		player.connection.send(new ClientboundShowDialogPacket(Holder.direct(dialog(id, realm, asker, destination))));
	}

	/** The id the open offer's answer comes back under, or null where none stands. */
	public static @Nullable Identifier pending(ServerPlayer player) {
		Offer open = PENDING.get(player.getUUID());
		return open == null || clock.getAsLong() - open.madeAt() >= LIFETIME ? null : open.id();
	}

	/** Whether this click was an answer to a leave offer; one that names no offer standing is dropped. */
	public static boolean handle(ServerPlayer player, Identifier id, Optional<Tag> payload) {
		if (!id.getNamespace().equals(NAMESPACE) || !id.getPath().startsWith(PREFIX)) return false;
		Offer offer = PENDING.get(player.getUUID());
		if (offer == null || !offer.id().equals(id)) {
			Pandorical.LOGGER.warn("[pandorical] {} answered a leave offer they don't have open: {}", player.getName().getString(), id);
			return true;
		}
		PENDING.remove(player.getUUID(), offer);
		String choice = payload.orElse(null) instanceof CompoundTag tag ? tag.getStringOr(CHOICE, "") : "";
		if (!choice.equals(LEAVE)) return true;
		if (offer.shownTo() != player || player.level().dimension() != offer.where()
				|| clock.getAsLong() - offer.madeAt() >= LIFETIME) {
			Pandorical.LOGGER.info("[pandorical] {} accepted a leave offer that no longer stands", player.getName().getString());
			return true;
		}

		VisitApi.Result result = Visits.INSTANCE.leave(player, VisitApi.Reason.PLAYER);
		switch (result) {
			case LEFT, NOT_HELD -> {
				// Looked up again: a keeper's way out may have handed them on.
				ServerPlayer now = player.level().getServer().getPlayerList().getPlayer(player.getUUID());
				if (now == null) return true;
				try {
					offer.afterLeaving().accept(now);
				} catch (RuntimeException e) {
					Pandorical.LOGGER.error("[pandorical] The move after {} left {} failed", player.getName().getString(), offer.realm().getString(), e);
				}
			}
			case REFUSED -> player.sendSystemMessage(Component.empty().append(offer.realm()).append(" did not let you go"), true);
			case DEAD -> {}
		}
		return true;
	}

	/** Where a teleport goes, for the offer: "the Nether at 10, 64, -3", or the realm it is in. */
	public static Component place(ServerLevel level, Vec3 at) {
		RealmApi.Realm realm = Realms.INSTANCE.of(level.dimension());
		BlockPos pos = BlockPos.containing(at);
		return Component.empty().append(realm != null ? realm.name() : worldName(level.dimension()))
			.append(" at " + pos.getX() + ", " + pos.getY() + ", " + pos.getZ());
	}

	private static Component worldName(ResourceKey<Level> dimension) {
		if (dimension == Level.OVERWORLD) return Component.literal("the Overworld");
		if (dimension == Level.NETHER) return Component.literal("the Nether");
		if (dimension == Level.END) return Component.literal("the End");
		return Component.literal(dimension.identifier().getPath().replace('_', ' '));
	}

	static ConfirmationDialog dialog(Identifier id, Component realm, @Nullable Component asker, Component destination) {
		Component text = asker == null
			? Component.literal("Leave ").append(realm).append(" to go to ").append(destination).append("?")
			: Component.empty().append(asker).append(" wants to bring you to ").append(destination)
				.append(". Leave ").append(realm).append(" to go?");
		text = Component.empty().append(text).append(" Your things come back as they do when you leave by its own way.");
		CommonDialogData common = new CommonDialogData(realm, Optional.empty(), true, false, DialogAction.CLOSE,
			List.of(new PlainMessage(text, PlainMessage.DEFAULT_WIDTH)), List.of());
		return new ConfirmationDialog(common, button("Leave and go", id, LEAVE), button("Stay", id, STAY));
	}

	private static ActionButton button(String label, Identifier id, String choice) {
		CompoundTag tag = new CompoundTag();
		tag.putString(CHOICE, choice);
		return new ActionButton(new CommonButtonData(Component.literal(label), CommonButtonData.DEFAULT_WIDTH),
			Optional.of(new StaticAction(new ClickEvent.Custom(id, Optional.of(tag)))));
	}
}
