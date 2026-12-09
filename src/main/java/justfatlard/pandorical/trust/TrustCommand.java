package justfatlard.pandorical.trust;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.arguments.StringArgument;
import justfatlard.pandorical.api.Capabilities;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.form.Forms;
import justfatlard.pandorical.api.Trust;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.commands.suggestions.SuggestionProviders;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.gamerules.GameRules;

import java.util.Arrays;
import java.util.UUID;

import net.minecraft.commands.CommandPermissionLevels;
/**
 * {@code /pandorical trust}: the page, or the same choices by name for a console or a vanilla
 * client. Ops only. A player is named as a word rather than an entity, so one who is offline can be
 * set too; the names offered are everyone the server has seen.
 */
public final class TrustCommand {
	private TrustCommand() {}

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		PandoricalApi.commandHelp().describe("/pandorical trust",
			"Ops: who may fight other players, use fire and lava, use explosives, or hurt others' animals.");
		PandoricalApi.commandHelp().describe("/pandorical trust <player> <pvp|fire|explosives|animals> <on|off|default>",
			"Ops: set one player's trust by name, online or not.");
		PandoricalApi.commandHelp().describe("/pandorical trust everyone <pvp|fire|explosives|animals> <on|off>",
			"Ops: the default for anyone not set by name. PvP's is the pvp gamerule.");

		dispatcher.register(Commands.literal("pandorical")
			.then(Commands.literal("trust")
				.requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
				.executes(context -> show(context.getSource()))
				.then(Commands.literal("everyone")
					.then(Commands.argument("what", StringArgument.word()).suggests(SWITCHES)
						.then(Commands.argument("value", StringArgument.word())
							.suggests(SuggestionProviders.serverOnly((server, c, b) -> SuggestionContext.suggest(new String[] {"on", "off"}, b)))
							.executes(context -> everyone(context.getSource(),
								StringArgument.getString(context, "what"), StringArgument.getString(context, "value"))))))
				.then(Commands.argument("player", StringArgument.word())
					.suggests(SuggestionProviders.serverOnly((server, context, builder) -> SuggestionContext.suggest(
						TrustBook.get(server).known().values(), builder)))
					.then(Commands.argument("what", StringArgument.word()).suggests(SWITCHES)
						.then(Commands.argument("value", StringArgument.word())
							.suggests(SuggestionProviders.serverOnly((server, c, b) -> SuggestionContext.suggest(new String[] {"on", "off", "default"}, b)))
							.executes(context -> player(context.getSource(), StringArgument.getString(context, "player"),
								StringArgument.getString(context, "what"), StringArgument.getString(context, "value"))))))));
	}

	private static final SuggestionProvider<CommandSourceStack> SWITCHES = SuggestionProviders.serverOnly(
		(server, context, builder) -> SuggestionContext.suggest(Arrays.stream(Trust.values()).map(Trust::id), builder));

	private static int show(CommandSourceStack source) {
		if (source.getEntity() instanceof ServerPlayer op && Forms.wanted(op)) {
			TrustScreen.openForm(op);
			return 1;
		}
		if (source.getEntity() instanceof ServerPlayer op && PandoricalApi.hasCapability(op, Capabilities.SCREENS)) {
			TrustScreen.open(op);
			return 1;
		}
		MinecraftServer server = source.getServer();
		TrustBook book = TrustBook.get(server);
		StringBuilder line = new StringBuilder("Everyone:");
		for (Trust what : Trust.values()) line.append(' ').append(what.id()).append(' ').append(onOff(TrustRules.byDefault(server.overworld(), what)));
		source.sendSuccess(() -> Component.literal(line.toString()), false);
		book.known().forEach((id, name) -> {
			StringBuilder own = new StringBuilder();
			for (Trust what : Trust.values()) {
				Boolean choice = book.choice(id, what);
				if (choice != null) own.append(' ').append(what.id()).append(' ').append(onOff(choice));
			}
			if (!own.isEmpty()) source.sendSuccess(() -> Component.literal(name + ":" + own), false);
		});
		return 1;
	}

	private static int everyone(CommandSourceStack source, String whatId, String value) {
		Trust what = Trust.byId(whatId);
		if (what == null || !(value.equals("on") || value.equals("off"))) return fail(source);
		MinecraftServer server = source.getServer();
		boolean on = value.equals("on");
		if (what == Trust.PVP) server.overworld().getGameRules().set(GameRules.PVP, on, server);
		else TrustBook.get(server).chooseDefault(what, on);
		source.sendSuccess(() -> Component.literal("Everyone: " + what.id() + " " + value), true);
		return 1;
	}

	private static int player(CommandSourceStack source, String name, String whatId, String value) {
		Trust what = Trust.byId(whatId);
		if (what == null || !(value.equals("on") || value.equals("off") || value.equals("default"))) return fail(source);
		MinecraftServer server = source.getServer();
		TrustBook book = TrustBook.get(server);
		ServerPlayer online = server.getPlayerList().getPlayerByName(name);
		if (online != null) book.remember(online.getUUID(), online.getGameProfile().name());
		UUID who = online != null ? online.getUUID() : book.byName(name);
		if (who == null) {
			source.sendFailure(Component.literal("No player called " + name + " has been on this server."));
			return 0;
		}
		book.choose(who, what, value.equals("default") ? null : value.equals("on"));
		source.sendSuccess(() -> Component.literal(book.known().get(who) + ": " + what.id() + " " + value), true);
		return 1;
	}

	private static String onOff(boolean on) {
		return on ? "on" : "off";
	}

	private static int fail(CommandSourceStack source) {
		source.sendFailure(Component.literal("Switches: pvp, fire, explosives, animals; values: on, off, default."));
		return 0;
	}
}
