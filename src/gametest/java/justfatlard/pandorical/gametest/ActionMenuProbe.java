package justfatlard.pandorical.gametest;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import justfatlard.pandorical.api.ActionMenuApi;
import justfatlard.pandorical.api.PandoricalApi;
import net.minecraft.commands.Commands;

import java.util.List;

import java.util.concurrent.atomic.AtomicInteger;

/** A command any player may run, counting how often it was: what an action menu button sends. */
public final class ActionMenuProbe implements ModInitializer {
	static final AtomicInteger RUNS = new AtomicInteger();

	/** What a mod promoting a button looks like, for the test that checks one arrives. */
	static final String MENU_ID = "pandorical-gametest:probe";
	/** Named to sort last, so leading the first page can only be the top menu's doing. */
	static final String TOP_MENU_ID = "pandorical-gametest:probe_top";

	@Override
	public void onInitialize() {
		CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) ->
			dispatcher.register(Commands.literal("actionmenuprobe").executes(context -> RUNS.incrementAndGet())
				// A word under it only an op may say, as follow-me's "nobody" is: the button for it is an op's.
				.then(Commands.literal("op")
					.requires(Commands.hasPermission(net.minecraft.commands.CommandPermissionLevels.LEVEL_GAMEMASTERS))
					.executes(context -> RUNS.incrementAndGet()))));
		PandoricalApi.commandHelp().describe("/actionmenuprobe", "Counts its runs, for the tests of action menu buttons");
		// Gated the way most mods gate an operator command, by the game's own check, and run only
		// through a subcommand, so that check is the first thing on it to be placed.
		CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) ->
			dispatcher.register(Commands.literal("opprobe")
				.requires(Commands.hasPermission(net.minecraft.commands.CommandPermissionLevels.LEVEL_GAMEMASTERS))
				.then(Commands.literal("run").executes(context -> 1))));
		PandoricalApi.commandHelp().describe("/opprobe", "Does nothing, for the test that an operator command is listed under its mod");

		PandoricalApi.actionMenus().suggestMenu(MENU_ID, "Probe menu", List.of(
			ActionMenuApi.Button.runs("minecraft:paper", "Probe", "actionmenuprobe"),
			ActionMenuApi.Button.runs("minecraft:command_block", "Probe op", "actionmenuprobe op"),
			ActionMenuApi.Button.runs("sprite:minecraft:icon/checkmark", "Probe sprite", "actionmenuprobe")));
		PandoricalApi.actionMenus().suggestTopMenu(TOP_MENU_ID, "Zz probe top", List.of(
			ActionMenuApi.Button.runs("minecraft:emerald", "Probe top", "actionmenuprobe top")));
		PandoricalApi.actionMenus().suggestButton(
			ActionMenuApi.Button.runs("minecraft:stone", "Probe again", "actionmenuprobe"));
		PandoricalApi.actionMenus().suggestTopButton(
			ActionMenuApi.Button.runs("minecraft:diamond", "Probe first", "actionmenuprobe"));
	}
}
