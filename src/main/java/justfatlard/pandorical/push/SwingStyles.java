package justfatlard.pandorical.push;

import justfatlard.pandorical.api.SwingStyle;
import justfatlard.pandorical.api.SwingStyleApi;
import justfatlard.pandorical.protocol.SwingStylesS2C;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.enchantment.Enchantment;

import java.util.ArrayList;
import java.util.List;

/**
 * The server's swing styles, declared once by the mods and told to each player as they arrive.
 * Declarations are the mods', not a world's, so they outlive a server stop; only the server held to
 * reach players already online is let go.
 */
public final class SwingStyles implements SwingStyleApi {
	public static final SwingStyles INSTANCE = new SwingStyles();

	private static final List<SwingStylesS2C.Rule> RULES = new ArrayList<>();
	private static volatile MinecraftServer server;

	private SwingStyles() {}

	public static void register() {
		ServerLifecycleEvents.SERVER_STARTED.register(started -> server = started);
		ServerLifecycleEvents.SERVER_STOPPED.register(stopped -> server = null);
	}

	@Override
	public void style(ResourceKey<Enchantment> enchantment, SwingStyle style) {
		add(SwingStylesS2C.ENCHANTMENT, enchantment.identifier(), style);
	}

	@Override
	public void style(TagKey<Item> items, SwingStyle style) {
		add(SwingStylesS2C.ITEM_TAG, items.location(), style);
	}

	@Override
	public boolean canSee(ServerPlayer player) {
		return ServerPlayNetworking.canSend(player, SwingStylesS2C.TYPE);
	}

	private static void add(int kind, Identifier id, SwingStyle style) {
		if (style == null) throw new IllegalArgumentException("a swing style for " + id + " is null");
		SwingStylesS2C payload;
		synchronized (RULES) {
			var rule = new SwingStylesS2C.Rule(kind, id, style.windUp(), style.snap(), style.landing(), style.cockBack());
			// Declared again, it keeps its place in the order.
			int at = -1;
			for (int i = 0; i < RULES.size(); i++) {
				if (RULES.get(i).kind() == kind && RULES.get(i).id().equals(id)) at = i;
			}
			if (at >= 0) RULES.set(at, rule);
			else RULES.add(rule);
			payload = new SwingStylesS2C(List.copyOf(RULES));
		}
		MinecraftServer running = server;
		if (running == null) return;
		running.execute(() -> {
			for (ServerPlayer player : running.getPlayerList().getPlayers()) send(player, payload);
		});
	}

	/** On arrival, once the handshake is done: a client registers the channel exactly when it can draw these. */
	public static void sendTo(ServerPlayer player) {
		SwingStylesS2C payload;
		synchronized (RULES) {
			if (RULES.isEmpty()) return;
			payload = new SwingStylesS2C(List.copyOf(RULES));
		}
		send(player, payload);
	}

	private static void send(ServerPlayer player, SwingStylesS2C payload) {
		if (ServerPlayNetworking.canSend(player, SwingStylesS2C.TYPE)) ServerPlayNetworking.send(player, payload);
	}
}
