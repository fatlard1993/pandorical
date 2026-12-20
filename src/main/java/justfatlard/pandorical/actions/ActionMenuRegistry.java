package justfatlard.pandorical.actions;

import justfatlard.pandorical.Pandorical;
import justfatlard.pandorical.api.ActionMenuApi;
import justfatlard.pandorical.keybind.KeybindPool;
import justfatlard.pandorical.protocol.ActionMenusS2C;
import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.context.CommandContextBuilder;
import com.mojang.brigadier.tree.CommandNode;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * What every mod says belongs on a button, assembled into menus to offer a joining player.
 *
 * <p>Two kinds come out of here. The server's own menu is built rather than declared: every
 * keybind any mod has claimed already has a name and a slot, so each becomes a button without
 * anybody asking, and declared commands join them. A mod with more to say gets its own menu.
 */
public final class ActionMenuRegistry implements ActionMenuApi {
	public static final ActionMenuRegistry INSTANCE = new ActionMenuRegistry();

	/** Stable, because the client remembers by it. Never change it. */
	private static final String SERVER_MENU_ID = "pandorical:server";
	private static final String SERVER_MENU_NAME = "Server";
	/** Stable, because the client remembers by it. Never change it. */
	private static final String KEYS_MENU_ID = "pandorical:keys";
	private static final String KEYS_MENU_NAME = "Keys";

	/** What a keybind button wears when its mod has not said. A compass points at nothing. */
	private static final String DEFAULT_ICON = "minecraft:compass";

	/** As many as the payload carries. */
	private static final int MAX_MENUS = 16;
	private static final int MAX_BUTTONS = 64;

	private final List<Button> declaredButtons = new CopyOnWriteArrayList<>();
	private final List<Button> topButtons = new CopyOnWriteArrayList<>();
	private final Map<String, String> promotedKeybinds = new LinkedHashMap<>();
	private final Map<String, ActionMenusS2C.Menu> declaredMenus = new LinkedHashMap<>();
	private final java.util.Set<String> topMenus = new java.util.LinkedHashSet<>();

	private ActionMenuRegistry() {}

	@Override
	public void suggestButton(Button button) {
		if (button == null || button.command() == null || button.command().isBlank()) {
			Pandorical.LOGGER.warn("Ignoring action button with no command");
			return;
		}
		declaredButtons.add(button);
	}

	@Override
	public void suggestTopButton(Button button) {
		if (button == null || button.command() == null || button.command().isBlank()) {
			Pandorical.LOGGER.warn("Ignoring first-page action button with no command");
			return;
		}
		topButtons.add(button);
	}

	@Override
	public void suggestMenu(String id, String name, List<Button> buttons) {
		if (id == null || id.isBlank() || buttons == null || buttons.isEmpty()) {
			Pandorical.LOGGER.warn("Ignoring action menu '{}' with no id or no buttons", id);
			return;
		}
		if (declaredMenus.containsKey(id)) {
			Pandorical.LOGGER.warn("Action menu id '{}' already suggested - ignoring", id);
			return;
		}
		if (buttons.size() > MAX_BUTTONS) {
			Pandorical.LOGGER.warn("Action menu '{}' has {} buttons; only the first {} are sent",
				id, buttons.size(), MAX_BUTTONS);
		}

		List<ActionMenusS2C.Button> wire = new ArrayList<>();
		for (Button button : buttons.subList(0, Math.min(buttons.size(), MAX_BUTTONS))) {
			wire.add(new ActionMenusS2C.Button(
				icon(button.icon()), text(button.label()), text(button.command()),
				text(button.keyMapping())));
		}
		// No key: two mods both claiming one would fight over it, and the player has a screen for
		// picking keys that this cannot see.
		declaredMenus.put(id, new ActionMenusS2C.Menu(id, text(name), "", wire));
		Pandorical.LOGGER.info("Action menu suggested: '{}' (\"{}\", {} buttons)",
			id, name, wire.size());
	}

	@Override
	public void suggestTopMenu(String id, String name, List<Button> buttons) {
		int before = declaredMenus.size();
		suggestMenu(id, name, buttons);
		if (declaredMenus.size() > before) topMenus.add(id);
	}

	@Override
	public void promoteKeybind(String keybindId, String icon) {
		if (keybindId == null || icon == null || icon.isBlank()) {
			// Both siblings say so when they refuse, and this one refusing in silence is the
			// button that never appears with nothing in the log to say why.
			Pandorical.LOGGER.warn(
				"[pandorical] promoteKeybind({}, {}) needs both a keybind id and an icon - ignored",
				keybindId, icon);
			return;
		}
		promotedKeybinds.put(keybindId, icon);
	}

	/** As {@link #commandButtons()}, less the ones whose command this player may not run. */
	public List<Button> commandButtons(ServerPlayer player) {
		List<Button> out = new ArrayList<>(commandButtons());
		out.removeIf(button -> !usable(player, button.command()));
		return out;
	}

	/**
	 * Whether the player may run a button's command. One whose word is an op's would only answer
	 * "unknown command", so it is left off their menus instead. A key button, with no command, always;
	 * so is a command that fails for any other reason, which is its mod's to answer as it always has.
	 *
	 * <p>Asked as the menus are sent, at the join: an op made or unmade mid-visit sees the change at
	 * the next one. A {@code {player}} stands in as the player's own name, which any player argument
	 * takes, so the question is only ever whether the command is theirs.
	 */
	public static boolean usable(ServerPlayer player, String command) {
		if (command == null || command.isBlank()) return true;
		String name = player.getGameProfile().name();
		String line = (command.startsWith("/") ? command.substring(1) : command)
			.replace("{players}", name).replace("{player}", name);
		var dispatcher = justfatlard.pandorical.settings.ModCommands.dispatcher();
		// Not built yet: nothing to ask, so the button stays, as every button did before this was asked.
		if (dispatcher == null) return true;
		CommandSourceStack source = player.createCommandSourceStack();
		ParseResults<CommandSourceStack> parse = dispatcher.parse(line, source);
		if (!parse.getReader().canRead()) return true;
		// Where the reading stopped: the word it could not take, and the node it stopped under.
		String rest = parse.getReader().getRemaining();
		String word = rest.split(" ", 2)[0];
		CommandContextBuilder<CommandSourceStack> context = parse.getContext().getLastChild();
		CommandNode<CommandSourceStack> under = context.getNodes().isEmpty()
			? context.getRootNode() : context.getNodes().getLast().getNode();
		CommandNode<CommandSourceStack> refused = under.getChild(word);
		return refused == null || refused.canUse(source);
	}

	private static ActionMenusS2C.Menu usableBy(ServerPlayer player, ActionMenusS2C.Menu menu) {
		List<ActionMenusS2C.Button> buttons = new ArrayList<>(menu.buttons());
		if (!buttons.removeIf(button -> !usable(player, button.command()))) return menu;
		return new ActionMenusS2C.Menu(menu.id(), menu.name(), menu.key(), buttons);
	}

	/** Every button a mod suggested that runs a command, labelled with its menu where it has one. */
	public List<Button> commandButtons() {
		List<Button> out = new ArrayList<>();
		for (Button button : topButtons) out.add(button);
		for (Button button : declaredButtons) out.add(button);
		for (ActionMenusS2C.Menu menu : declaredMenus.values()) {
			for (ActionMenusS2C.Button button : menu.buttons()) {
				if (button.command().isEmpty()) continue;
				out.add(new Button(button.icon(), menu.name() + ": " + button.label(), button.command(), ""));
			}
		}
		return out;
	}

	private static String icon(String icon) {
		return icon == null || icon.isBlank() ? DEFAULT_ICON : icon;
	}

	private static String text(String value) {
		return value == null ? "" : value;
	}

	/**
	 * The server's own menu: Pandorical's own pages, a button for every claimed keybind, then every
	 * declared command.
	 *
	 * <p>Only keybinds a mod actually put forward, never every one it claimed. A menu that mirrored
	 * the controls screen would be a slower controls screen; what earns a place here is the thing
	 * you would otherwise have to remember a command for.
	 *
	 * <p>Built at send time rather than at registration, because keybind slots are claimed in mod
	 * load order and a menu assembled halfway through that would be missing whoever loaded last.
	 */
	private ActionMenusS2C.Menu serverMenu() {
		List<ActionMenusS2C.Button> buttons = new ArrayList<>();

		// Pandorical's own way back to what it showed once - the brief, what changed, the mods
		// screen - first, before anything a mod put here.
		buttons.add(new ActionMenusS2C.Button("minecraft:oak_sign", "About this server", "pandorical brief", ""));
		buttons.add(new ActionMenusS2C.Button("minecraft:writable_book", "What's new", "pandorical changes", ""));
		buttons.add(new ActionMenusS2C.Button("minecraft:bookshelf", "Mods", "pandorical mods", ""));
		buttons.add(new ActionMenusS2C.Button("minecraft:comparator", "Settings", "pandorical settings", ""));
		buttons.add(new ActionMenusS2C.Button("minecraft:bell", "Notices", "pandorical notices", ""));

		for (KeybindPool.Claim claim : KeybindPool.INSTANCE.claims()) {
			String icon = promotedKeybinds.get(claim.id());
			if (icon == null) continue;
			buttons.add(new ActionMenusS2C.Button(
				icon, claim.displayName(), "", "key.pandorical.action" + (claim.slot() + 1)));
		}
		for (Button declared : declaredButtons) {
			buttons.add(new ActionMenusS2C.Button(
				icon(declared.icon()), text(declared.label()), text(declared.command()), ""));
		}

		if (buttons.size() > MAX_BUTTONS) buttons = buttons.subList(0, MAX_BUTTONS);
		return new ActionMenusS2C.Menu(SERVER_MENU_ID, SERVER_MENU_NAME, "", buttons);
	}

	/**
	 * Every keybind a mod claimed, each a button that presses it, apart from the server's menu.
	 *
	 * <p>The server's menu stays the few a mod put forward, but a keybind past the pool's first
	 * slots has no default key and no controller button, and for a player on a pad a menu is the
	 * only way to press it at all. So every one is here, in a menu of its own, where it costs the
	 * keyboard player nothing.
	 */
	private ActionMenusS2C.Menu keysMenu() {
		List<ActionMenusS2C.Button> buttons = new ArrayList<>();
		for (KeybindPool.Claim claim : KeybindPool.INSTANCE.claims()) {
			buttons.add(new ActionMenusS2C.Button(icon(promotedKeybinds.get(claim.id())), claim.displayName(), "",
				"key.pandorical.action" + (claim.slot() + 1)));
		}
		if (buttons.size() > MAX_BUTTONS) buttons = buttons.subList(0, MAX_BUTTONS);
		return new ActionMenusS2C.Menu(KEYS_MENU_ID, KEYS_MENU_NAME, "", buttons);
	}

	/**
	 * The game's own, which every client has whether the server runs one mod or none.
	 *
	 * <p>Only the corners: things worth reaching for and not worth a key of their own. Inventory,
	 * chat, the command line, swapping hands and dropping are all things a player does constantly
	 * and already has a finger on, and putting them here would be a slower way to do a fast thing.
	 *
	 * <p>The player list is left out for a different reason: the game shows it only while its key
	 * is held, and a button holds a key only as long as the press that pressed it, so it would be
	 * gone the moment the button was let go. The social screen is the one that actually lists who is on.
	 */
	private static ActionMenusS2C.Menu gameMenu() {
		List<ActionMenusS2C.Button> buttons = new ArrayList<>();
		// Not a head: a head on a button means "pick somebody", and this picks nobody.
		buttons.add(key("minecraft:name_tag", "Players", "key.socialInteractions"));
		buttons.add(key("minecraft:knowledge_book", "Advancements", "key.advancements"));
		buttons.add(key("minecraft:spyglass", "Perspective", "key.togglePerspective"));
		buttons.add(key("minecraft:painting", "Screenshot", "key.screenshot"));
		return new ActionMenusS2C.Menu("pandorical:game", "Game", "", buttons);
	}

	private static ActionMenusS2C.Button key(String icon, String label, String mapping) {
		return new ActionMenusS2C.Button(icon, label, "", mapping);
	}

	/** @hidden Called once the player is ready, beside the keybind declarations. */
	public void offerTo(ServerPlayer player) {
		if (!ServerPlayNetworking.canSend(player, ActionMenusS2C.TYPE)) return;

		// The order the first page shows them in: a mod's leading menu, then every other mod's by
		// name, then the server's and the game's, which a player reaches for least. Load order
		// would put them wherever the mod loader happened to, different on every server.
		List<ActionMenusS2C.Menu> menus = new ArrayList<>();
		if (!topButtons.isEmpty()) {
			List<ActionMenusS2C.Button> top = new ArrayList<>();
			for (Button button : topButtons) {
				top.add(new ActionMenusS2C.Button(icon(button.icon()), text(button.label()), text(button.command()), ""));
			}
			menus.add(new ActionMenusS2C.Menu(ActionMenusS2C.TOP_MENU_ID, "Menus", "", top));
		}
		List<ActionMenusS2C.Menu> rest = new ArrayList<>();
		for (ActionMenusS2C.Menu menu : declaredMenus.values()) {
			if (topMenus.contains(menu.id())) menus.add(menu);
			else rest.add(menu);
		}
		rest.sort(java.util.Comparator.comparing(menu -> menu.name().toLowerCase(java.util.Locale.ROOT)));
		menus.addAll(rest);
		menus.add(serverMenu());
		menus.add(keysMenu());
		menus.add(gameMenu());
		menus.replaceAll(menu -> usableBy(player, menu));
		menus.removeIf(menu -> menu.buttons().isEmpty());

		if (menus.isEmpty()) return;
		if (menus.size() > MAX_MENUS) menus = menus.subList(0, MAX_MENUS);
		ServerPlayNetworking.send(player, new ActionMenusS2C(menus));
	}
}
