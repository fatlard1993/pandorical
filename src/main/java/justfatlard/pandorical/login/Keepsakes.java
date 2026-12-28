package justfatlard.pandorical.login;

import com.google.common.collect.MapMaker;
import justfatlard.pandorical.Pandorical;
import justfatlard.pandorical.api.KeepsakeApi;
import justfatlard.pandorical.mixin.ServerCommonConnectionAccessor;
import justfatlard.pandorical.protocol.KeepsakeStoreS2C;
import justfatlard.pandorical.protocol.KeepsakesAskConfigS2C;
import justfatlard.pandorical.protocol.KeepsakesConfigC2S;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationNetworking;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ConfigurationTask;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import net.minecraft.server.network.ServerConfigurationPacketListenerImpl;
import net.minecraft.util.Util;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

public final class Keepsakes implements KeepsakeApi {
	public static final Keepsakes INSTANCE = new Keepsakes();

	private Keepsakes() {}

	/**
	 * By connection, not by player: two logins can be under way in one name, and what one game
	 * handed over must not speak for the other. Weak, as a login dropped partway says no goodbye.
	 */
	private final Map<Connection, Map<String, String>> received = new MapMaker().weakKeys().makeMap();

	private static Connection connectionOf(ServerCommonPacketListenerImpl handler) {
		return ((ServerCommonConnectionAccessor) handler).pandorical$connection();
	}

	private String serverId;

	public synchronized String serverId() {
		if (serverId != null) return serverId;
		Path file = FabricLoader.getInstance().getConfigDir().resolve("pandorical").resolve("server-id");
		try {
			if (Files.exists(file)) {
				String read = Files.readString(file).trim();
				if (read.matches("[0-9a-f-]{36}")) return serverId = read;
			}
			serverId = UUID.randomUUID().toString();
			Files.createDirectories(file.getParent());
			justfatlard.pandorical.ConfigFiles.write(file, serverId + "\n");
		} catch (IOException e) {
			Pandorical.LOGGER.warn("[pandorical] could not keep the server id at {}: {}", file, e.getMessage());
			if (serverId == null) serverId = UUID.randomUUID().toString();
		}
		return serverId;
	}

	public void begin(ServerConfigurationPacketListenerImpl handler) {
		received.remove(connectionOf(handler));
	}

	public boolean askable(ServerConfigurationPacketListenerImpl handler) {
		return ServerConfigurationNetworking.canSend(handler, KeepsakesAskConfigS2C.TYPE);
	}

	public void answered(ServerConfigurationPacketListenerImpl handler, KeepsakesConfigC2S payload) {
		Map<String, String> kept = new ConcurrentHashMap<>();
		for (Map.Entry<String, String> entry : payload.values().entrySet()) {
			if (kept.size() >= MOST_KEYS) break;
			if (entry.getKey().length() > LONGEST_KEY || entry.getValue().length() > LONGEST_VALUE) continue;
			kept.put(entry.getKey(), entry.getValue());
		}
		received.put(connectionOf(handler), kept);
		try {
			handler.completeTask(Task.TYPE);
		} catch (IllegalStateException e) {
			// Answered after the wait ran out; the login already went on.
		}
	}

	public void forget(ServerCommonPacketListenerImpl handler) {
		received.remove(connectionOf(handler));
	}

	@Override
	public String get(ServerPlayer player, String key) {
		Map<String, String> values = player.connection == null ? null : received.get(connectionOf(player.connection));
		return values == null ? null : values.get(key);
	}

	@Override
	public boolean canKeep(ServerPlayer player) {
		return ServerPlayNetworking.canSend(player, KeepsakeStoreS2C.TYPE);
	}

	@Override
	public void put(ServerPlayer player, String key, String value) {
		if (key.length() > LONGEST_KEY || value.length() > LONGEST_VALUE) {
			throw new IllegalArgumentException("keepsake '" + key + "' is over the limit: keys " + LONGEST_KEY
				+ " characters, values " + LONGEST_VALUE);
		}
		if (value.isEmpty()) {
			remove(player, key);
			return;
		}
		if (!canKeep(player)) return;
		received.computeIfAbsent(connectionOf(player.connection), k -> new ConcurrentHashMap<>()).put(key, value);
		ServerPlayNetworking.send(player, new KeepsakeStoreS2C(serverId(), key, value));
	}

	@Override
	public void remove(ServerPlayer player, String key) {
		Map<String, String> values = player.connection == null ? null : received.get(connectionOf(player.connection));
		if (values != null) values.remove(key);
		if (ServerPlayNetworking.canSend(player, KeepsakeStoreS2C.TYPE)) {
			ServerPlayNetworking.send(player, new KeepsakeStoreS2C(serverId(), key, ""));
		}
	}

	/** Holds the login for the answer, but not past the wait: keepsakes must never hang a login. */
	public static final class Task implements ConfigurationTask {
		public static final Type TYPE = new Type("pandorical:keepsakes");
		private static final long WAIT_MILLIS = 10_000L;

		private long startedAt;

		@Override
		public void start(Consumer<Packet<?>> sender) {
			startedAt = Util.getMillis();
			sender.accept(ServerConfigurationNetworking.createClientboundPacket(
				new KeepsakesAskConfigS2C(INSTANCE.serverId())));
		}

		@Override
		public boolean tick() {
			return Util.getMillis() - startedAt > WAIT_MILLIS;
		}

		@Override
		public Type type() {
			return TYPE;
		}
	}
}
