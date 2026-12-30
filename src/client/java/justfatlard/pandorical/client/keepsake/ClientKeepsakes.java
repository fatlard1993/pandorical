package justfatlard.pandorical.client.keepsake;

import justfatlard.pandorical.api.KeepsakeApi;
import justfatlard.pandorical.client.mixin.ClientCommonListenerAccessor;
import justfatlard.pandorical.protocol.KeepsakeStoreS2C;
import justfatlard.pandorical.protocol.KeepsakesAskConfigS2C;
import justfatlard.pandorical.protocol.KeepsakesConfigC2S;
import net.fabricmc.fabric.api.client.networking.v1.ClientConfigurationNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.Connection;

import java.util.Locale;
import java.util.Map;

/**
 * One keepsake file per server id, address the player connected to, and account they play as. Not
 * the id alone: any server that has seen an id could claim it, but not the player's address.
 */
public final class ClientKeepsakes {
	private ClientKeepsakes() {}

	/** Stores are accepted only on the connection that asked. */
	private record Asked(Connection connection, String serverId, KeepsakeFile file) {}

	private static volatile Asked asked;

	/**
	 * Lets go of the last connection asked on: left in place until the next server asked, it kept
	 * the world it belonged to alive after it closed. Called before that next ask can arrive.
	 */
	public static void forget() {
		asked = null;
	}

	public static void register() {
		ClientConfigurationNetworking.registerGlobalReceiver(KeepsakesAskConfigS2C.TYPE, (payload, context) -> {
			var listener = (ClientCommonListenerAccessor) context.packetListener();
			Asked now = new Asked(listener.pandorical$connection(), payload.serverId(), new KeepsakeFile(
				FabricLoader.getInstance().getConfigDir().resolve("pandorical").resolve("keepsakes"),
				payload.serverId(), addressOf(listener.pandorical$serverData()), Minecraft.getInstance().getUser().getName()));
			asked = now;
			context.responseSender().sendPacket(new KeepsakesConfigC2S(now.file().read()));
		});

		ClientPlayNetworking.registerGlobalReceiver(KeepsakeStoreS2C.TYPE, (payload, context) -> {
			Asked now = asked;
			if (now == null || now.connection() != context.player().connection.getConnection()) return;
			if (!now.serverId().equals(payload.serverId())) return;
			if (payload.key().length() > KeepsakeApi.LONGEST_KEY || payload.value().length() > KeepsakeApi.LONGEST_VALUE) return;

			Map<String, String> values = now.file().read();
			if (payload.value().isEmpty()) values.remove(payload.key());
			else if (values.containsKey(payload.key()) || values.size() < KeepsakeApi.MOST_KEYS) values.put(payload.key(), payload.value());
			else return;
			now.file().write(values);
		});
	}

	/** Every local world shares one file. */
	private static String addressOf(ServerData server) {
		if (server == null) return "local";
		ServerAddress address = ServerAddress.parseString(server.ip);
		return address.getHost().toLowerCase(Locale.ROOT) + ":" + address.getPort();
	}
}
