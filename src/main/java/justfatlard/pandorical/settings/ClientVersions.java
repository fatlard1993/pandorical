package justfatlard.pandorical.settings;

import com.mojang.brigadier.CommandDispatcher;
import justfatlard.pandorical.Pandorical;
import justfatlard.pandorical.api.ClientKind;
import justfatlard.pandorical.api.NoticeApi;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.entitykind.EntityKinds;
import justfatlard.pandorical.login.ClientKinds;
import justfatlard.pandorical.protocol.ClientModFilesC2S;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.fabricmc.loader.api.SemanticVersion;
import net.fabricmc.loader.api.VersionParsingException;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.commands.CommandPermissionLevels;
/**
 * What each player's game is actually running, written to the server log and answerable in game.
 *
 * <p>Most "it looks wrong for me" reports come down to a client older than the server: a
 * Pandorical or Fabric API the launcher has not caught up yet. The client already reports its
 * loaded mods by their own metadata, which is what is running rather than what is sitting in the
 * folder; this says it out loud.
 */
public final class ClientVersions {
    private ClientVersions() {}

    /** The last line logged for each player, so a report that changed nothing is not logged twice. */
    private static final Map<UUID, String> LOGGED = new ConcurrentHashMap<>();

    /** Named first, in this order; everything else after them by id. */
    private static final List<String> FIRST = List.of("pandorical", "fabric-api", "minecraft", "fabricloader");

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        PandoricalApi.commandHelp().describe("/pandorical clients",
            "Which Pandorical and mods each player's game is running. Ops only.");
        dispatcher.register(Commands.literal("pandorical")
            .then(Commands.literal("clients")
                .requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                .executes(context -> list(context.getSource()))));
    }

    /** At the handshake: every Pandorical client sends one, however old. */
    public static void hello(ServerPlayer player, int protocol) {
        Pandorical.LOGGER.info("[pandorical] {}: Pandorical protocol v{}, {}", player.getName().getString(),
            protocol, EntityKinds.understandsBodies(player) ? "draws mod entities"
            : EntityKinds.understands(player) ? "draws mod entities on a vanilla base only"
            : "shown mod entities as their vanilla fallback");
    }

    /** At joining, for a game that never registered Pandorical's channels at all. */
    public static void vanilla(ServerPlayer player) {
        Pandorical.LOGGER.info("[pandorical] {}: {}", player.getName().getString(), withoutPandorical(player));
    }

    private static String withoutPandorical(ServerPlayer player) {
        return ClientKinds.of(player.getUUID()) == ClientKind.BEDROCK ? "Bedrock, through Geyser" : "no Pandorical";
    }

    /** When the client reports its mods, on joining and after every change it makes to them. */
    public static void reported(ServerPlayer player, List<ClientModFilesC2S.Entry> entries) {
        String line = summary(entries);
        if (line.equals(LOGGED.put(player.getUUID(), line))) return;
        Pandorical.LOGGER.info("[pandorical] {} runs {}", player.getName().getString(), line);
        entries.stream().filter(e -> e.enabled() && e.id().equals(Pandorical.MOD_ID)).findFirst()
            .ifPresent(e -> tellIfBehind(player, e.version(), Pandorical.modVersion()));
    }

    static final String OUTDATED_KIND = "pandorical:outdated";

    /**
     * A Pandorical older than the server's still joins, and still works, short of everything
     * added since: a shaped sound comes as a pile of plain ones, a block drawn as another. Nothing
     * says why, so it is said here. How to update is the launcher's business, not the server's,
     * so the notice says only that it is needed.
     */
    private static void tellIfBehind(ServerPlayer player, String client, String server) {
        if (!behind(client, server)) return;
        PandoricalApi.notices().offer(player, new NoticeApi.Notice("outdated", OUTDATED_KIND, "minecraft:clock",
            outdatedSummary(client, server),
            List.of(new NoticeApi.Choice("ok", "minecraft:lime_dye", "OK")), 0));
    }

    static String outdatedSummary(String client, String server) {
        return "Your game's Pandorical is out of date (" + client + ", this server runs " + server
            + "). Some things may look or sound wrong until you update it.";
    }

    /** Whether the client's version is older than the server's: false for anything either cannot parse. */
    static boolean behind(String client, String server) {
        try {
            return SemanticVersion.parse(client).compareTo((net.fabricmc.loader.api.Version) SemanticVersion.parse(server)) < 0;
        } catch (VersionParsingException | RuntimeException e) {
            return false;
        }
    }

    public static void forget(UUID player) {
        LOGGED.remove(player);
    }

    /**
     * The headline versions, then every other mod, then what is switched off. Fabric API's own
     * modules are left out: they all carry its version, and fifty of them bury the rest.
     */
    static String summary(List<ClientModFilesC2S.Entry> entries) {
        List<String> head = new ArrayList<>();
        for (String id : FIRST) {
            entries.stream().filter(e -> e.enabled() && e.id().equals(id)).findFirst()
                .ifPresent(e -> head.add(e.id() + " " + e.version()));
        }
        List<String> rest = entries.stream()
            .filter(e -> e.enabled() && !FIRST.contains(e.id()) && !plumbing(e.id()))
            .sorted(Comparator.comparing(ClientModFilesC2S.Entry::id))
            .map(e -> e.id() + " " + e.version())
            .toList();
        List<String> off = entries.stream().filter(e -> !e.enabled())
            .map(e -> e.id() + (e.version().isEmpty() ? "" : " " + e.version()))
            .sorted().toList();

        StringBuilder out = new StringBuilder(String.join(", ", head));
        if (!rest.isEmpty()) out.append("; mods: ").append(String.join(", ", rest));
        if (!off.isEmpty()) out.append("; switched off: ").append(String.join(", ", off));
        // A development client loads its mods from folders, not jars, and reports none of them.
        return out.isEmpty() ? "nothing it could name (a development client?)" : out.toString();
    }

    private static boolean plumbing(String id) {
        return id.startsWith("fabric-") || id.equals("java") || id.equals("mixinextras");
    }

    private static int list(CommandSourceStack source) {
        var players = source.getServer().getPlayerList().getPlayers();
        for (ServerPlayer player : players) {
            String line;
            if (!PandoricalApi.isAvailable(player)) {
                line = withoutPandorical(player);
            } else {
                List<ClientModFilesC2S.Entry> files = ClientMods.filesOf(player);
                line = files.isEmpty() ? "Pandorical, too old to report its version" : summary(files);
            }
            String said = player.getName().getString() + ": " + line;
            source.sendSuccess(() -> Component.literal(said), false);
        }
        return players.size();
    }
}
