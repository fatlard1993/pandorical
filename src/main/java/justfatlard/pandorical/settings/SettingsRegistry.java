package justfatlard.pandorical.settings;

import justfatlard.pandorical.api.Capabilities;
import justfatlard.pandorical.api.ComponentBuilder;
import justfatlard.pandorical.api.ComponentType;
import justfatlard.pandorical.api.ModPageApi;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.ScreenBuilder;
import justfatlard.pandorical.api.SettingsApi;
import justfatlard.pandorical.api.Viewport;
import justfatlard.pandorical.form.SimpleForm;
import justfatlard.pandorical.keybind.KeybindPool;
import justfatlard.pandorical.protocol.ClientSettingS2C;
import justfatlard.pandorical.protocol.ComponentDef;
import justfatlard.pandorical.protocol.ComponentUpdate;
import justfatlard.pandorical.screen.Viewports;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Predicate;

public final class SettingsRegistry implements SettingsApi {

    /**
     * When a setting that needs a restart takes effect. A world of your own runs no server to
     * restart: what it waits for is the world being opened again.
     */
    static String restartLine(Kind kind, boolean dedicated) {
        if (kind == Kind.CLIENT) return "takes effect when you restart your game.";
        if (!dedicated) return "takes effect when you next open this world.";
        return kind == Kind.SERVER ? "takes effect when the server restarts." : "takes effect after a restart.";
    }
    public static final String SCREEN_TYPE = "pandorical:settings";

    /** Declaration order is section order. */
    public enum Kind { PLAYER, CLIENT, SERVER }

    /**
     * Whether this player's client can take a command onto a menu. Asked of the channel that
     * carries it rather than of a capability or a version: the client that can receive it is the
     * one that registered this receiver, and an older one leaves the button off its screen rather
     * than showing one that does nothing.
     */
    private static boolean canAddToMenus(ServerPlayer player) {
        return ServerPlayNetworking.canSend(player, justfatlard.pandorical.protocol.AddToMenuS2C.TYPE);
    }

    /**
     * Whether a usage line leaves the player somewhere to type. A button sends one fixed string,
     * so a slot of any shape - {@code <required>}, {@code [optional]}, {@code (one|other)} - or an
     * arrow to another command means there is nothing a button could send.
     */
    private static boolean takesArguments(String usage) {
        return usage.contains("<") || usage.contains("[")
            || usage.contains("(") || usage.contains("\u2192");
    }

    private static final int LIST_X = 8;
    private static final int LIST_Y = 20;
    private static final int LIST_ROW = 22;
    private static final int TABS_Y = 44;
    private static final int PANE_Y = 68;
    private static final int GUTTER = 8;
    private static final int LINE = 10;
    private static final int ROW = 24;
    private static final int CONTROL_W = 84;
    /** The square a choice's shape preview is drawn in, at the left end of its control. */
    private static final int PREVIEW = 16;
    private static final int INDENT = 8;
    private static final int MOST_LINES = 800;
    private static final String HEADING_COLOR = "#303030";
    private static final String LABEL_COLOR = "#404040";
    private static final String HINT_COLOR = "#707070";
    private static final String OPS_COLOR = "#B02828";
    private static final String BADGE_COLOR = "#FF4A76B8";
    private static final String OPS_BADGE_COLOR = "#FFB02828";
    private static final String RULE_COLOR = "#FF8C8C8C";
    private static final String CODE_BG_COLOR = "#FFB8B8B8";
    private static final String CODE_COLOR = "#1C2C3C";
    private static final String QUOTE_BAR_COLOR = "#FF9A9A9A";
    private static final String BADGE_TEXT_COLOR = "#FFFFFFFF";

    private record Layout(int width, int height, int listW, int paneX, int paneW, int listH, int paneH) {
        private static final int LEAST_W = 320;
        private static final int LEAST_H = 230;
        private static final int MOST_W = 560;
        private static final int MOST_H = 420;
        private static final int MARGIN = 8;

        static Layout fit(Viewport view) {
            int width = Math.clamp(view.width() - 2 * MARGIN, LEAST_W, MOST_W);
            int height = Math.clamp(view.height() - 2 * MARGIN, LEAST_H, MOST_H);
            int listW = Math.clamp(width * 3 / 10, 104, 150);
            int paneX = LIST_X + listW + GUTTER;
            return new Layout(width, height, listW, paneX, width - paneX - GUTTER, height - 52, height - PANE_Y - 32);
        }

        /** Clear of the scrollbar, with spare for a client font wider than {@link Glyphs} measures. */
        int proseW() { return paneW - 12; }

        int labelW(int controlW) { return paneW - controlW - 14; }

        int mostControlW() { return paneW - 10 - 60; }
    }

    private final List<GroupImpl> groups = new ArrayList<>();
    private final Map<String, SettingImpl<?>> byId = new HashMap<>();
    private final Map<UUID, String> openScreens = new ConcurrentHashMap<>();
    private record Shown(String mod, String tab) {}

    private final Map<UUID, Integer> rebinding = new ConcurrentHashMap<>();
    private final Map<UUID, Shown> shown = new ConcurrentHashMap<>();
    /** The client reports every scroll, so a rebuilt list comes back at the same place. */
    private final Map<UUID, Integer> listScroll = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> paneScroll = new ConcurrentHashMap<>();
    /**
     * The docs pages a player has opened from a mod's readme, the one showing last, so Back returns
     * to the page they came from. The readme tab shows the last; none, or another mod's, is the readme.
     */
    private final Map<UUID, Trail> trails = new ConcurrentHashMap<>();
    private record Trail(String mod, List<String> pages) {}
    /** Pages deep a trail goes before its oldest is dropped: Back is for retracing, not a history. */
    private static final int MOST_TRAIL = 16;
    /** What the player has typed in the search box, kept while they open one mod after another. */
    private final Map<UUID, String> searches = new ConcurrentHashMap<>();
    /** The list as last built, so a search can hide and move its rows without rebuilding the screen. */
    private final Map<UUID, ListState> lists = new ConcurrentHashMap<>();
    /** Sections each player has folded or unfolded against how they start, by section id. */
    private final Map<UUID, java.util.Set<String>> flipped = new ConcurrentHashMap<>();
    /** An entry a player is typing for a list and has not added yet, by setting id. */
    private final Map<UUID, Map<String, String>> drafts = new ConcurrentHashMap<>();
    /** Why the last value a player typed into a setting was refused, by setting id. */
    private final Map<UUID, Map<String, String>> refusals = new ConcurrentHashMap<>();
    /**
     * Part of every text field's id, moved on whenever the page's values change under the fields.
     * The client keeps what was typed in a field across a rebuild when the field's id is the same,
     * which is what lets a page be rebuilt mid-typing; a reset or a removed entry has to show the
     * new values instead, so those rebuild with new ids.
     */
    private final Map<UUID, Integer> fieldGeneration = new ConcurrentHashMap<>();

    /** One mod's row: which group it is in, what a search matches, and its components with their offsets. */
    private record Row(int group, String haystack, List<String> ids, List<Integer> dys) {}

    private record ListState(String screenId, List<Row> rows, int listH) {}

    /** Where each row and group heading sits for a search; -1 is hidden. */
    private record Placed(int[] rowY, int[] headY, int height) {}

    private static final String[] GROUP_HEADINGS = {"Only on your client", "On this server", "Switched off"};

    /**
     * Each group headed only when a row of it is shown, the shown rows packed below their heading.
     * A search matches a mod's name, id, authors or description, ignoring case.
     */
    private static Placed place(List<Row> rows, String query) {
        String q = query.strip().toLowerCase(java.util.Locale.ROOT);
        int[] rowY = new int[rows.size()];
        int[] headY = {-1, -1, -1};
        int y = 0;
        for (int g = 0; g < GROUP_HEADINGS.length; g++) {
            for (int i = 0; i < rows.size(); i++) {
                Row row = rows.get(i);
                if (row.group() != g) continue;
                if (!q.isEmpty() && !row.haystack().contains(q)) {
                    rowY[i] = -1;
                    continue;
                }
                if (headY[g] < 0) {
                    headY[g] = y + 4;
                    y += LINE + 4;
                }
                rowY[i] = y;
                y += LIST_ROW;
            }
        }
        return new Placed(rowY, headY, y);
    }

    private final SecondPress removals = new SecondPress();

    public void forget(UUID player) {
        flipped.remove(player);
        drafts.remove(player);
        refusals.remove(player);
        fieldGeneration.remove(player);
        searches.remove(player);
        lists.remove(player);
        openScreens.remove(player);
        rebinding.remove(player);
        shown.remove(player);
        listScroll.remove(player);
        paneScroll.remove(player);
        trails.remove(player);
        removals.forget(player);
    }

    /** Once, after the screen and keybind APIs exist. */
    public void init() {
        PandoricalApi.screens().onActionFallback(SCREEN_TYPE, (player, data) -> press(player, data.get("_componentId"), data));
        PandoricalApi.screens().onAction(SCREEN_TYPE, "close", (player, data) -> {
            String id = openScreens.remove(player.getUUID());
            if (id != null) PandoricalApi.screens().close(player, id);
        });
        PandoricalApi.screens().onClose(SCREEN_TYPE, player -> {
            if (rebinding.remove(player.getUUID()) != null) {
                PandoricalApi.keybindsImpl().requestRebind(player, -1);
            }
            openScreens.remove(player.getUUID());
            shown.remove(player.getUUID());
            removals.forget(player.getUUID());
            listScroll.remove(player.getUUID());
            paneScroll.remove(player.getUUID());
            trails.remove(player.getUUID());
            drafts.remove(player.getUUID());
            refusals.remove(player.getUUID());
        });
        PandoricalApi.keybindsImpl().onBindingsReported((player, changed) -> {
            if (changed || isRebinding(player)) refreshKeybinds(player);
        });
    }

    @Override
    public Group group(String modId, String modName) {
        return group(modId, modName, Kind.PLAYER);
    }

    @Override
    public Group serverGroup(String modId, String modName) {
        return group(modId, modName, Kind.SERVER);
    }

    public Group clientGroup(String modId, String modName) {
        return group(modId, modName, Kind.CLIENT);
    }

    private Group group(String modId, String modName, Kind kind) {
        for (GroupImpl group : groups) {
            if (group.modId.equals(modId) && group.kind == kind) {
                // Each declaration starts outside any section: a mod's page is shared by every part
                // of the mod that declares on it, and one part's heading is not the next part's.
                group.section = null;
                return group;
            }
        }
        GroupImpl group = new GroupImpl(modId, modName, kind);
        groups.add(group);
        return group;
    }

    public static boolean isOp(ServerPlayer player) {
        return player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
    }

    public boolean groupIsServer(SettingImpl<?> setting) {
        return setting.group.server;
    }

    public boolean isEmpty() {
        return byId.isEmpty();
    }

    public List<GroupImpl> groups() {
        return groups;
    }

    public SettingImpl<?> find(String modId, String key) {
        return byId.get(modId + ":" + key);
    }

    /** As the player left it if it is open, since a window resize asks again; else fresh. */
    @Override
    public void open(ServerPlayer player) {
        Shown was = openScreens.containsKey(player.getUUID()) ? shown.get(player.getUUID()) : null;
        open(player, was == null ? null : was.mod(), was == null ? null : was.tab());
    }

    public void open(ServerPlayer player, String selectedId) {
        open(player, selectedId, null);
    }

    private List<GroupImpl> groupsFor(String modId, ServerPlayer player) {
        List<GroupImpl> out = new ArrayList<>();
        for (GroupImpl group : groups) {
            if (!group.modId.equals(modId) || group.shown(player).isEmpty()) continue;
            if (group.server && !isOp(player)) continue;
            out.add(group);
        }
        out.sort((a, b) -> a.kind.compareTo(b.kind));
        return out;
    }

    public void open(ServerPlayer player, String selectedId, String tab) {
        Layout at = Layout.fit(Viewports.of(player));
        // Three lists, not one: the player's own first, because a hundred server mods push
        // anything below them off the screen.
        List<ModCatalog.ModInfo> onServer = new ArrayList<>(ModCatalog.all());
        onServer.sort(Comparator.comparing(mod -> mod.name().toLowerCase()));

        List<ModCatalog.ModInfo> onClient = new ArrayList<>();
        for (ModCatalog.ModInfo mine : ClientMods.of(player)) {
            if (onServer.stream().noneMatch(mod -> mod.id().equals(mine.id()))) onClient.add(mine);
        }
        onClient.sort(Comparator.comparing(mod -> mod.name().toLowerCase()));

        List<ModCatalog.ModInfo> mods = new ArrayList<>(onClient);
        mods.addAll(onServer);
        int clientCount = onClient.size();
        int serverCount = onServer.size();

        List<ModCatalog.ModInfo> off = new ArrayList<>();
        java.util.Set<String> listed = new java.util.HashSet<>();
        for (ModCatalog.ModInfo mod : mods) listed.add(mod.id());
        for (var entry : ClientMods.filesOf(player)) {
            // Switched off but still running until a restart: listed once, where it runs, with Enable
            if (entry.enabled() || listed.contains(entry.id())) continue;
            off.add(new ModCatalog.ModInfo(entry.id(), entry.name(), entry.version(),
                "", "Switched off on your client.", List.of()));
        }
        off.sort(Comparator.comparing(mod -> mod.name().toLowerCase()));
        mods.addAll(off);
        ModCatalog.ModInfo selected = null;
        if (selectedId != null) {
            for (ModCatalog.ModInfo mod : mods) {
                if (mod.id().equals(selectedId)) selected = mod;
            }
        }
        if (selected == null) {
            for (ModCatalog.ModInfo mod : mods) {
                if (!groupsFor(mod.id(), player).isEmpty()) { selected = mod; break; }
            }
            if (selected == null && !mods.isEmpty()) selected = mods.get(0);
        }
        List<String> tabs = new ArrayList<>();
        if (selected != null) {
            tabs.add("readme");
            if (!groupsFor(selected.id(), player).isEmpty()) tabs.add("settings");
            if (!ModCommands.of(selected.id(), player).isEmpty()) tabs.add("commands");
            if (!PandoricalApi.keybindsImpl().claimsOf(selected.id()).isEmpty()) tabs.add("keybinds");
            if (justfatlard.pandorical.changelog.Changelog.INSTANCE.hasNotes(selected.id())) {
                tabs.add("changes");
            }
        }
        String at_tab = tab != null && tabs.contains(tab) ? tab
            : tabs.contains("settings") ? "settings" : "readme";

        ScreenBuilder screen = new ScreenBuilder(SCREEN_TYPE).size(at.width, at.height).title("Mods");
        screen.panel("frame", 0, 0, at.width, at.height, Map.of());
        String query = searches.getOrDefault(player.getUUID(), "");
        screen.component(new ComponentBuilder("search", ComponentType.TEXT_INPUT)
            .bounds(LIST_X, 3, at.listW, 14)
            .prop(ComponentType.PROP_PLACEHOLDER, "Search mods")
            .prop(ComponentType.PROP_MAX_LENGTH, "64")
            .prop(ComponentType.PROP_VALUE, query));

        List<Row> rows = new ArrayList<>();
        for (int i = 0; i < mods.size(); i++) {
            ModCatalog.ModInfo mod = mods.get(i);
            int group = i < clientCount ? 0 : i < clientCount + serverCount ? 1 : 2;
            String haystack = (mod.name() + "\n" + mod.id() + "\n" + mod.authors() + "\n" + mod.description())
                .toLowerCase(java.util.Locale.ROOT);
            rows.add(new Row(group, haystack, new ArrayList<>(), new ArrayList<>()));
        }
        Placed placed = place(rows, query);

        List<ComponentDef> names = new ArrayList<>();
        // A heading before the first shown of each kind, so the three groups read as three groups
        // without every row having to repeat which one it is in. All three are built, so a search
        // can bring one back.
        for (int g = 0; g < GROUP_HEADINGS.length; g++) {
            names.add(new ComponentBuilder("head:" + g, ComponentType.TEXT)
                .bounds(0, Math.max(0, placed.headY()[g]), at.listW - 8, LINE)
                .prop(ComponentType.PROP_TEXT, GROUP_HEADINGS[g])
                .prop(ComponentType.PROP_VISIBLE, String.valueOf(placed.headY()[g] >= 0))
                .prop(ComponentType.PROP_COLOR, HINT_COLOR).build());
        }
        // Room is kept for icons on every row, so the names line up, whenever any row has one.
        List<String> icons = new ArrayList<>();
        boolean anyIcon = false;
        for (ModCatalog.ModInfo mod : mods) {
            String icon = ModIcons.textureFor(player, mod.id());
            icons.add(icon);
            anyIcon |= !icon.isEmpty();
        }
        int iconW = anyIcon ? 18 : 0;
        int buttonW = at.listW - 8 - iconW;
        int index = -1;
        for (ModCatalog.ModInfo mod : mods) {
            index++;
            int y = Math.max(0, placed.rowY()[index]);
            int first = names.size();
            if (!icons.get(index).isEmpty()) {
                names.add(new ComponentBuilder("icon:" + index, ComponentType.SPRITE)
                    .bounds(0, y + 2, 16, 16)
                    .prop(ComponentType.PROP_TEXTURE, icons.get(index))
                    .prop(ComponentType.PROP_COLOR, "#00000000").build());
            }
            boolean lit = selected != null && mod.id().equals(selected.id());
            // Counted apart, because they are not the same thing to the person reading them:
            // yours are settings you can change, and the ops ones are settings you may only be
            // able to look at. One badge summing both said a mod had six things for you when two
            // of them were, and coloured all six as though none were.
            int yours = 0;
            int theirs = 0;
            for (GroupImpl group : groupsFor(mod.id(), player)) {
                int shown = group.shown(player).size();
                if (group.server) theirs += shown; else yours += shown;
            }
            int badgesW = badgeWidth(yours) + badgeWidth(theirs);
            if (yours > 0 && theirs > 0) badgesW += 2;
            names.add(new ComponentBuilder("mod:" + mod.id(), ComponentType.BUTTON)
                .bounds(iconW, y, badgesW > 0 ? buttonW - badgesW - 4 : buttonW, 20)
                .prop(ComponentType.PROP_LABEL, mod.name())
                .prop(ComponentType.PROP_STYLE, lit ? "pressed" : "default").build());
            // Ops on the outside, yours nearer the name: the one you can act on sits closer.
            int opsX = iconW + buttonW - badgeWidth(theirs);
            badge(names, "ops:" + mod.id(), opsX, y, theirs, OPS_BADGE_COLOR);
            int yoursX = (theirs > 0 ? opsX - 2 : iconW + buttonW) - badgeWidth(yours);
            badge(names, "own:" + mod.id(), yoursX, y, yours, BADGE_COLOR);
            boolean shownRow = placed.rowY()[index] >= 0;
            Row row = rows.get(index);
            for (int k = first; k < names.size(); k++) {
                ComponentDef def = names.get(k);
                row.ids().add(def.id());
                row.dys().add(def.y() - y);
                if (!shownRow) names.set(k, hidden(def));
            }
        }
        int y = placed.height();
        // Measured, not counted. The panel scrolls in rows, and the three group headings are not
        // rows: telling it there were only as many rows as mods left the last heading's worth of
        // height below the floor, and what sat there was the end of "Switched off" - the mods
        // somebody opened this screen to turn back on.
        int contentRows = (y + LIST_ROW - 1) / LIST_ROW;
        int visible = at.listH / LIST_ROW;
        int offset = Math.max(0, Math.min(listScroll.getOrDefault(player.getUUID(), 0), contentRows - visible));
        screen.scrollPanel("mods", LIST_X, LIST_Y, at.listW, at.listH, Map.of(
            "item_height", String.valueOf(LIST_ROW),
            "visible_items", String.valueOf(visible),
            "total_items", String.valueOf(contentRows),
            "scroll_offset", String.valueOf(offset),
            "show_scrollbar", String.valueOf(y > at.listH)), names);

        if (selected != null) {
            // Along the name's row, right to left: Disable outermost, then what other mods offer
            // for this page. The name and authors are clipped short of them, not run underneath.
            int right = at.paneX + at.paneW;
            // A mod of the player's own can be switched off, and one they have switched off can be
            // put back. Never a server mod: that jar is not on their machine and not theirs.
            String file = fileOf(player, selected.id());
            if (file != null) {
                boolean on = !file.endsWith(".disabled");
                screen.button("modfile:" + file, right - 66, TABS_Y - 24, 66, 20, Map.of(
                    ComponentType.PROP_LABEL, on ? "Disable" : "Enable",
                    ComponentType.PROP_TOOLTIP, on
                        ? "Rename its jar to .disabled. Takes effect when you restart."
                        : "Put its jar back. Takes effect when you restart."));
                right -= 66 + 4;
            }
            if (ClientMods.configurable(player, selected.id())
                    && ServerPlayNetworking.canSend(player, justfatlard.pandorical.protocol.OpenModConfigS2C.TYPE)) {
                screen.button("configure", right - 66, TABS_Y - 24, 66, 20, Map.of(
                    ComponentType.PROP_LABEL, "Configure",
                    ComponentType.PROP_TOOLTIP, "Open this mod's own settings screen"));
                right -= 66 + 4;
            }
            List<ModPageApi.@Nullable Button> offered = ModPages.INSTANCE.buttonsFor(player, selected.id());
            for (int i = 0; i < offered.size(); i++) {
                ModPageApi.Button button = offered.get(i);
                if (button == null) continue;
                int w = Glyphs.width(button.label()) + 16;
                // Half the row stays the name's, however many mods offer something.
                if (right - w < at.paneX + at.paneW / 2) break;
                Map<String, String> props = new HashMap<>();
                props.put(ComponentType.PROP_LABEL, button.label());
                if (!button.tooltip().isEmpty()) props.put(ComponentType.PROP_TOOLTIP, button.tooltip());
                screen.button("page:" + i, right - w, TABS_Y - 24, w, 20, props);
                right -= w + 4;
            }
            int nameW = right - at.paneX;
            screen.component(new ComponentBuilder("name", ComponentType.TEXT)
                .bounds(at.paneX, 20, nameW, 12)
                .prop(ComponentType.PROP_TEXT, Glyphs.clip(selected.name() + "  " + selected.version(), nameW))
                .prop(ComponentType.PROP_COLOR, HEADING_COLOR));
            screen.component(new ComponentBuilder("authors", ComponentType.TEXT)
                .bounds(at.paneX, 32, nameW, 12)
                .prop(ComponentType.PROP_TEXT, Glyphs.clip(selected.authors().isEmpty() ? selected.id() : selected.authors(), nameW))
                .prop(ComponentType.PROP_COLOR, HINT_COLOR));
            int gap = 4;
            int tabW = Math.min(70, (at.paneW - gap * (tabs.size() - 1)) / Math.max(1, tabs.size()));
            for (int i = 0; i < tabs.size(); i++) {
                String name = tabs.get(i);
                screen.button("tab:" + name, at.paneX + i * (tabW + gap), TABS_Y, tabW, 20, Map.of(
                    ComponentType.PROP_LABEL_KEY, "pandorical.mods." + name,
                    ComponentType.PROP_STYLE, name.equals(at_tab) ? "pressed" : "default"));
            }

            if (at_tab.equals("settings")) makeRoom(player, selected.id(), null);
            List<ComponentDef> about = new ArrayList<>();
            int height = switch (at_tab) {
                case "settings" -> settingsPane(player, selected, about, at);
                case "commands" -> commandsPane(player, selected, about, at);
                case "keybinds" -> keybindsPane(player, selected, about, at);
                case "changes" -> changesPane(selected, about, at);
                default -> readmePane(player, selected, about, at);
            };
            int lines = (height + LINE - 1) / LINE;
            int paneOffset = Math.max(0, Math.min(paneScroll.getOrDefault(player.getUUID(), 0), lines - at.paneH / LINE));
            screen.scrollPanel("about", at.paneX, PANE_Y, at.paneW, at.paneH, Map.of(
                "item_height", String.valueOf(LINE),
                "visible_items", String.valueOf(at.paneH / LINE),
                "total_items", String.valueOf(lines),
                "scroll_offset", String.valueOf(paneOffset),
                "scroll_step", "2",
                "show_scrollbar", String.valueOf(lines > at.paneH / LINE)), about);
        }

        screen.button("close", at.width / 2 - 40, at.height - 26, 80, 20,
            Map.of(ComponentType.PROP_LABEL_KEY, "pandorical.settings.close"));
        // An older client has no such channel.
        if (ServerPlayNetworking.canSend(player, justfatlard.pandorical.protocol.OpenModsFolderS2C.TYPE)) {
            screen.button("folder", LIST_X, at.height - 26, Math.min(at.listW, at.width / 2 - 44 - LIST_X), 20, Map.of(
                ComponentType.PROP_LABEL, "Mods folder",
                ComponentType.PROP_TOOLTIP, "Open your mods folder"));
        }
        lists.put(player.getUUID(), new ListState(screen.screenId(), rows, at.listH));

        openScreens.put(player.getUUID(), screen.screenId());
        shown.put(player.getUUID(), new Shown(selected == null ? null : selected.id(), at_tab));
        PandoricalApi.screens().open(player, screen.build());
    }

    private boolean isRebinding(ServerPlayer player) {
        return rebinding.containsKey(player.getUUID());
    }

    private void refreshKeybinds(ServerPlayer player) {
        Shown was = shown.get(player.getUUID());
        if (was == null || !"keybinds".equals(was.tab())) {
            rebinding.remove(player.getUUID());
            return;
        }
        rebinding.remove(player.getUUID());
        open(player, was.mod(), was.tab());
    }

    private static String sectionTitle(Kind kind) {
        return switch (kind) {
            case PLAYER -> "Your settings";
            case CLIENT -> "Your client's settings";
            case SERVER -> "Server settings";
        };
    }

    private static String sectionHint(Kind kind) {
        return switch (kind) {
            case PLAYER -> "Yours alone, kept on this server.";
            case CLIENT -> "Yours alone, kept by your game wherever you play.";
            case SERVER -> "One value for everyone. Ops only.";
        };
    }

    private int commandsPane(ServerPlayer player, ModCatalog.ModInfo mod, List<ComponentDef> out, Layout at) {
        List<ModCommands.Entry> entries = ModCommands.of(mod.id(), player);
        if (entries.isEmpty()) {
            out.add(prose("none", 2, "This mod has no commands.", HINT_COLOR, at));
            return LINE + 2;
        }
        boolean op = isOp(player);
        int y = 2;
        int n = 0;
        for (boolean ops : new boolean[] {false, true}) {
            List<ModCommands.Entry> section = new ArrayList<>();
            for (ModCommands.Entry entry : entries) {
                if (entry.ops() == ops) section.add(entry);
            }
            if (section.isEmpty()) continue;
            out.add(prose("cmdhead:" + ops, y, ops ? "Operators only" : "Anyone", ops ? OPS_COLOR : HEADING_COLOR, at));
            y += LINE + 2;
            if (ops && !op) {
                for (String line : Glyphs.wrap("Listed so you know they exist; the server will refuse them.", at.proseW())) {
                    out.add(prose("cmdhint:" + n++, y, line, HINT_COLOR, at));
                    y += LINE;
                }
            }
            y += 2;
            for (ModCommands.Entry entry : section) {
                boolean fixed = !takesArguments(entry.usage()) && (!ops || op);
                int textWidth = at.proseW() - (fixed ? ADD_W + GUTTER : 0);
                List<String> lines = Glyphs.wrap(entry.usage(), textWidth - INDENT);
                for (int i = 0; i < lines.size(); i++) {
                    out.add(new ComponentBuilder("cmd:" + n++, ComponentType.TEXT)
                        .bounds(i == 0 ? 0 : INDENT, y, textWidth, LINE)
                        .prop(ComponentType.PROP_TEXT, lines.get(i))
                        .prop(ComponentType.PROP_COLOR, CODE_COLOR).build());
                    if (i == 0 && fixed && canAddToMenus(player)) {
                        out.add(new ComponentBuilder("addcmd:" + entry.usage(), ComponentType.BUTTON)
                            .bounds(at.proseW() - ADD_W, y - 3, ADD_W, LINE + 5)
                            .prop(ComponentType.PROP_LABEL, "Add")
                            .prop(ComponentType.PROP_TOOLTIP, "Put this on one of your action menus")
                            .build());
                    }
                    y += LINE;
                }
                if (!entry.description().isEmpty()) {
                    for (String line : Glyphs.wrap(entry.description(), at.proseW() - INDENT)) {
                        out.add(prose("cmddesc:" + n++, y, line, HINT_COLOR, at, INDENT));
                        y += LINE;
                    }
                    y += 2;
                }
            }
            y += 6;
        }
        return y;
    }

    /** Room for the "Add" button beside a command that can be one. */
    private static final int ADD_W = 34;
    private static final int OPEN_W = 36;

    /** Whether this file is one the player's own client named, and so one it may be asked about. */
    private static boolean reportedByClient(ServerPlayer player, String file) {
        for (var entry : ClientMods.filesOf(player)) {
            if (entry.file().equals(file)) return true;
        }
        return false;
    }

    /**
     * This player's own jar for a mod as it is on disk now, a switched-off one over the name it was
     * loaded from; null where the mod is the server's rather than theirs.
     */
    private static String fileOf(ServerPlayer player, String modId) {
        String found = null;
        for (var entry : ClientMods.filesOf(player)) {
            if (!entry.id().equals(modId)) continue;
            if (!entry.enabled()) return entry.file();
            found = entry.file();
        }
        return found;
    }

    private static int badgeWidth(int count) {
        return count > 0 ? 8 + String.valueOf(count).length() * 6 : 0;
    }

    private static void badge(List<ComponentDef> out, String id, int x, int y, int count, String colour) {
        if (count <= 0) return;
        int w = badgeWidth(count);
        out.add(new ComponentBuilder("badge:" + id, ComponentType.SPRITE)
            .bounds(x, y + 5, w, 10)
            .prop(ComponentType.PROP_COLOR, colour).build());
        out.add(new ComponentBuilder("count:" + id, ComponentType.TEXT)
            .bounds(x, y + 6, w, 10)
            .prop(ComponentType.PROP_TEXT, String.valueOf(count))
            .prop(ComponentType.PROP_ALIGN, "center")
            .prop(ComponentType.PROP_SHADOW, "false")
            .prop(ComponentType.PROP_COLOR, BADGE_TEXT_COLOR).build());
    }

    private int keybindsPane(ServerPlayer player, ModCatalog.ModInfo mod, List<ComponentDef> out, Layout at) {
        var keybinds = PandoricalApi.keybindsImpl();
        List<KeybindPool.Claim> claims = keybinds.claimsOf(mod.id());
        if (claims.isEmpty()) {
            out.add(prose("none", 2, "This mod claims no keys.", HINT_COLOR, at));
            return LINE + 2;
        }
        int y = 2;
        int n = 0;
        boolean listening = KeybindPool.canRebind(player);
        if (!listening) {
            String why = PandoricalApi.hasCapability(player, Capabilities.KEYBINDS)
                ? "Your client is too old to rebind these here; update Pandorical to change them."
                : "Your client does not carry keybinds; these do nothing here.";
            for (String line : Glyphs.wrap(why, at.proseW())) {
                out.add(prose("keyhint:" + n++, y, line, HINT_COLOR, at));
                y += LINE;
            }
            y += 4;
        }
        Integer waiting = rebinding.get(player.getUUID());
        for (KeybindPool.Claim claim : claims) {
            boolean asking = waiting != null && waiting == claim.slot();
            String bound = keybinds.bindingOf(player, claim.slot());
            out.add(new ComponentBuilder("keyname:" + claim.slot(), ComponentType.TEXT)
                .bounds(0, y + 5, at.proseW() - CONTROL_W - GUTTER, LINE)
                .prop(ComponentType.PROP_TEXT, Glyphs.clip(claim.displayName(), at.proseW() - CONTROL_W - GUTTER))
                .prop(ComponentType.PROP_COLOR, LABEL_COLOR).build());
            out.add(new ComponentBuilder("key:" + claim.slot(), ComponentType.BUTTON)
                .bounds(at.proseW() - CONTROL_W, y, CONTROL_W, 20)
                .prop(ComponentType.PROP_LABEL, asking ? "> Press a key <"
                    : bound == null ? (listening ? "..." : "Unknown") : bound.isEmpty() ? "Not bound" : bound)
                .prop(ComponentType.PROP_ENABLED, String.valueOf(listening))
                .prop(ComponentType.PROP_STYLE, asking ? "pressed" : "default").build());
            y += ROW;
        }
        y += 4;
        for (String line : Glyphs.wrap(waiting != null
                ? "Press the key you want, or Escape to leave it as it is."
                : "Press a key's button, then the key you want it on.", at.proseW())) {
            out.add(prose("keyfoot:" + n++, y, line, HINT_COLOR, at));
            y += LINE;
        }
        return y;
    }

    private int settingsPane(ServerPlayer player, ModCatalog.ModInfo mod, List<ComponentDef> out, Layout at) {
        List<GroupImpl> sections = groupsFor(mod.id(), player);
        if (sections.isEmpty()) {
            out.add(prose("none", 2, "This mod has no settings.", HINT_COLOR, at));
            return LINE + 2;
        }
        int y = 2;
        int n = 0;
        for (GroupImpl group : sections) {
            String kind = group.kind.name().toLowerCase();
            out.add(prose("section:" + kind, y, sectionTitle(group.kind), HEADING_COLOR, at));
            y += LINE + 2;
            for (String line : Glyphs.wrap(sectionHint(group.kind), at.proseW())) {
                out.add(prose("hint:" + kind + ":" + n++, y, line, group.server ? OPS_COLOR : HINT_COLOR, at));
                y += LINE;
            }
            y += 4;
            boolean folded = false;
            for (Object item : group.items) {
                if (item instanceof SectionMark mark) {
                    folded = folded(player, mark);
                    if (group.anyShown(player, mark)) y += sectionRows(mark, folded, out, at, y);
                    continue;
                }
                if (folded) continue;
                if (item instanceof NoteMark note) {
                    for (String line : Glyphs.wrap(note.text(), at.proseW())) {
                        out.add(prose("note:" + n++, y, line, HINT_COLOR, at));
                        y += LINE;
                    }
                    y += 4;
                    continue;
                }
                SettingImpl<?> setting = (SettingImpl<?>) item;
                if (setting.visible(player)) y += setting.rows(player, out, at, y);
            }
            if (group.anyChanged(player)) {
                out.add(new ComponentBuilder("rsta:" + group.kind.name().toLowerCase(Locale.ROOT) + ":" + group.modId, ComponentType.BUTTON)
                    .bounds(at.paneW - 10 - RESET_ALL_W, y + 2, RESET_ALL_W, 20)
                    .prop(ComponentType.PROP_LABEL, "Reset all")
                    .prop(ComponentType.PROP_TOOLTIP, "Put every setting here back to its default")
                    .build());
                y += ROW + 2;
            }
            y += 6;
        }
        return y;
    }

    /**
     * The most the settings pane may hold: what a client takes in one component, {@link ComponentDef}'s
     * 1024 children, with room to spare. A page over it is not sent at all.
     */
    private static final int MOST_PANE_COMPONENTS = 1000;

    /**
     * Fold open sections until the page fits what a client will take, keeping {@code keep}: those the
     * player opened first, top down, then any that start open. Pandorical's own page, every heading
     * opened, came to more than a client takes, and a page over it never opened at all.
     */
    private void makeRoom(ServerPlayer player, String modId, @Nullable String keep) {
        if (paneSize(player, modId) <= MOST_PANE_COMPONENTS) return;
        List<SectionMark> open = new ArrayList<>();
        for (GroupImpl group : groupsFor(modId, player)) {
            for (Object item : group.items) {
                if (item instanceof SectionMark mark && !mark.id().equals(keep) && !folded(player, mark)) open.add(mark);
            }
        }
        open.sort(Comparator.comparing(mark -> !mark.collapsed()));
        java.util.Set<String> mine = flipped.computeIfAbsent(player.getUUID(), u -> ConcurrentHashMap.newKeySet());
        for (SectionMark mark : open) {
            if (!mine.remove(mark.id())) mine.add(mark.id());
            if (paneSize(player, modId) <= MOST_PANE_COMPONENTS) return;
        }
    }

    private int paneSize(ServerPlayer player, String modId) {
        List<ComponentDef> out = new ArrayList<>();
        settingsPane(player, new ModCatalog.ModInfo(modId, modId, "", "", "", List.of()), out, Layout.fit(Viewports.of(player)));
        return out.size();
    }

    private static final int RESET_W = 20;
    private static final int RESET_ALL_W = 70;
    private static final int FOLD_W = 14;

    /** A section's heading, with the button that folds it, and its description while open. */
    private int sectionRows(SectionMark mark, boolean folded, List<ComponentDef> out, Layout at, int y) {
        int top = y;
        y += 2;
        out.add(new ComponentBuilder("sec:" + mark.id(), ComponentType.BUTTON)
            .bounds(0, y, FOLD_W, FOLD_W)
            .prop(ComponentType.PROP_LABEL, folded ? "\u25B8" : "\u25BE")
            .prop(ComponentType.PROP_TOOLTIP, folded ? "Show this section" : "Fold this section away").build());
        out.add(new ComponentBuilder("sectitle:" + mark.id(), ComponentType.TEXT)
            .bounds(FOLD_W + 4, y + 3, at.proseW() - FOLD_W - 4, LINE)
            .prop(ComponentType.PROP_TEXT, Glyphs.clip(mark.title(), at.proseW() - FOLD_W - 4))
            .prop(ComponentType.PROP_COLOR, HEADING_COLOR).build());
        y += FOLD_W + 3;
        if (!folded && mark.description() != null) {
            int i = 0;
            for (String line : Glyphs.wrap(mark.description(), at.proseW() - INDENT)) {
                out.add(prose("secdesc:" + mark.id() + ":" + i++, y, line, HINT_COLOR, at, INDENT));
                y += LINE;
            }
        }
        return y - top + 3;
    }

    private boolean folded(ServerPlayer player, SectionMark mark) {
        java.util.Set<String> mine = flipped.get(player.getUUID());
        return mark.collapsed() != (mine != null && mine.contains(mark.id()));
    }

    private int generation(ServerPlayer player) {
        return fieldGeneration.getOrDefault(player.getUUID(), 0);
    }

    /** The page's values changed under its fields: rebuild them showing the new ones. */
    private void renewFields(ServerPlayer player) {
        fieldGeneration.merge(player.getUUID(), 1, Integer::sum);
    }

    private @Nullable String refusalOf(ServerPlayer player, String settingId) {
        Map<String, String> mine = refusals.get(player.getUUID());
        return mine == null ? null : mine.get(settingId);
    }

    /** @return whether the refusal shown for this setting changed, which moves the page's rows */
    private boolean refuse(ServerPlayer player, String settingId, @Nullable String why) {
        Map<String, String> mine = refusals.computeIfAbsent(player.getUUID(), u -> new ConcurrentHashMap<>());
        String was = why == null ? mine.remove(settingId) : mine.put(settingId, why);
        return !Objects.equals(was, why);
    }

    /** A client mod turned down what the page sent it: the reason goes under the setting. */
    public void clientRefused(ServerPlayer player, String settingId, String reason) {
        refuse(player, settingId, reason);
        if (openScreens.containsKey(player.getUUID())) reopen(player);
    }

    public void refreshIfOpen(ServerPlayer player) {
        if (openScreens.containsKey(player.getUUID())) reopen(player);
    }

    private void reopen(ServerPlayer player) {
        Shown was = shown.get(player.getUUID());
        open(player, was == null ? null : was.mod(), was == null ? null : was.tab());
    }

    /**
     * What this mod has changed, newest first.
     *
     * <p>The same notes a returning player is shown on the way in, kept somewhere they can be read
     * on purpose. The arrival notice is a moment and is gone once answered; this is the copy that
     * stays, for somebody who dismissed it, joined after it, or just wants to know what a mod has
     * been doing lately.
     */
    private int changesPane(ModCatalog.ModInfo mod, List<ComponentDef> out, Layout at) {
        Readme readme = new Readme(out, at);
        String running = mod.version();
        for (var released : justfatlard.pandorical.changelog.Changelog.INSTANCE.releases(mod.id())) {
            if (readme.n >= MOST_LINES) {
                readme.text(0, readme.y, "\u2026", HINT_COLOR, at.proseW());
                readme.y += LINE;
                break;
            }
            // The one running is worth marking: a player reading this wants to know which of these
            // they already have.
            readme.heading(2, released.version().equals(running)
                ? released.version() + "  (running here)" : released.version());
            for (String line : released.lines()) readme.paragraph(line, LABEL_COLOR, 0);
        }
        if (out.isEmpty()) {
            readme.text(0, 2, "This mod has not written anything down yet.", HINT_COLOR, at.proseW());
            readme.y = LINE + 2;
        }
        return Math.max(readme.y, 1);
    }

    private int readmePane(ServerPlayer player, ModCatalog.ModInfo mod, List<ComponentDef> out, Layout at) {
        ModCatalog.Docs docs = ModCatalog.docs(mod.id());
        Trail trail = trails.get(player.getUUID());
        if (trail != null && !trail.mod().equals(mod.id())) {
            trails.remove(player.getUUID());
            trail = null;
        }
        ModCatalog.Page open = trail == null ? null : docs.page(trail.pages().getLast());
        if (open != null) return docPane(player, docs, open, trail, out, at);
        Readme readme = new Readme(out, at);
        if (!mod.description().isEmpty()) readme.paragraph(mod.description(), LABEL_COLOR, 0);
        var facts = factsOf(player, mod.id());
        if (facts != null) {
            if (!facts.license().isEmpty()) readme.paragraph("License: " + facts.license(), HINT_COLOR, 0);
            if (!facts.contributors().isEmpty()) readme.paragraph("Contributors: " + facts.contributors(), HINT_COLOR, 0);
            if (!facts.bundled().isEmpty()) readme.paragraph("Includes: " + facts.bundled(), HINT_COLOR, 0);
            int x = 0;
            for (int i = 0; i < facts.links().size(); i++) {
                String label = facts.links().get(i).label();
                int w = Math.min(Glyphs.width(label) + 16, at.proseW());
                if (x > 0 && x + w > at.proseW()) {
                    x = 0;
                    readme.y += 22;
                }
                out.add(new ComponentBuilder("link:" + i, ComponentType.BUTTON)
                    .bounds(x, readme.y, w, 20)
                    .prop(ComponentType.PROP_LABEL, Glyphs.clip(label, w - 8))
                    .prop(ComponentType.PROP_TOOLTIP, facts.links().get(i).url()).build());
                x += w + 4;
            }
            if (!facts.links().isEmpty()) readme.y += 26;
        }
        List<ModCatalog.Line> lines = isOp(player) ? mod.readme() : ModCatalog.forPlayers(mod.readme());
        // A level-1 title repeats the mod name shown above the pane.
        int first = !lines.isEmpty() && lines.get(0).kind() == ModCatalog.Kind.HEADING && lines.get(0).level() == 1 ? 1 : 0;
        write(readme, lines, first, docs.readmeLinks(), docs);
        // A page the readme as shown never links is still the mod's to read, so it is listed after.
        java.util.Set<String> linked = new java.util.HashSet<>();
        for (var entry : docs.readmeLinks().entrySet()) {
            if (entry.getKey() < lines.size()) linked.addAll(entry.getValue());
        }
        List<ModCatalog.Page> more = new ArrayList<>();
        for (ModCatalog.Page page : docs.pages()) {
            if (!linked.contains(page.file())) more.add(page);
        }
        if (!more.isEmpty() && readme.n < MOST_LINES) {
            readme.heading(2, linked.isEmpty() ? "Pages" : "More pages");
            for (ModCatalog.Page page : more) readme.linked(List.of(page.file()), docs, () -> readme.item("\u2022", 0, page.title()));
        }
        if (out.isEmpty()) {
            readme.text(0, 2, "This mod shipped no readme.", HINT_COLOR, at.proseW());
            readme.y = LINE + 2;
        }
        return Math.max(readme.y, 1);
    }

    /**
     * A docs page, opened from the readme or from another page. Back retraces the way the player
     * came, and the page's own links to the readme or to other pages open them here as well.
     */
    private int docPane(ServerPlayer player, ModCatalog.Docs docs, ModCatalog.Page page, Trail trail,
            List<ComponentDef> out, Layout at) {
        Readme readme = new Readme(out, at);
        ModCatalog.Page back = trail.pages().size() > 1 ? docs.page(trail.pages().get(trail.pages().size() - 2)) : null;
        String label = "Back";
        out.add(new ComponentBuilder("docback", ComponentType.BUTTON)
            .bounds(0, 0, Glyphs.width(label) + 16, 20)
            .prop(ComponentType.PROP_LABEL, label)
            .prop(ComponentType.PROP_TOOLTIP, back == null ? "Back to the readme" : "Back to " + back.title()).build());
        readme.y = 26;
        List<ModCatalog.Line> lines = isOp(player) ? page.lines() : ModCatalog.forPlayers(page.lines());
        write(readme, lines, 0, page.links(), docs);
        return Math.max(readme.y, 1);
    }

    /**
     * The page an Open button names: {@code doc:<file>}, with {@code ~<n>} after a page's second and
     * later buttons, and no file for the readme.
     */
    static String pageNamed(String componentId) {
        String rest = componentId.substring("doc:".length());
        int end = rest.lastIndexOf(".md");
        return end < 0 ? ModCatalog.FRONT_PAGE : rest.substring(0, end + ".md".length());
    }

    /** Markdown lines from {@code first}, each with an Open button for every page it links. */
    private void write(Readme readme, List<ModCatalog.Line> lines, int first, Map<Integer, List<String>> links,
            ModCatalog.Docs docs) {
        for (int i = first; i < lines.size(); i++) {
            if (readme.n >= MOST_LINES) {
                readme.text(0, readme.y, "\u2026", HINT_COLOR, readme.at.proseW());
                readme.y += LINE;
                break;
            }
            ModCatalog.Line line = lines.get(i);
            List<String> pages = links.getOrDefault(i, List.of());
            if (line.kind() == ModCatalog.Kind.CODE) {
                int end = i;
                while (end + 1 < lines.size() && lines.get(end + 1).kind() == ModCatalog.Kind.CODE) end++;
                readme.code(lines.subList(i, end + 1));
                i = end;
                continue;
            }
            readme.linked(pages, docs, () -> {
                switch (line.kind()) {
                    case HEADING -> readme.heading(line.level(), line.text());
                    case TEXT -> readme.paragraph(line.text(), LABEL_COLOR, 0);
                    case BULLET -> readme.item("\u2022", line.level(), line.text());
                    case NUMBERED -> {
                        int space = line.text().indexOf(' ');
                        readme.item(space < 0 ? line.text() : line.text().substring(0, space), line.level(),
                            space < 0 ? "" : line.text().substring(space + 1));
                    }
                    case QUOTE -> readme.quote(line.text());
                    case RULE -> readme.rule();
                    case CODE -> { }
                }
            });
        }
    }

    /** What a mod says about itself: the server's own reading where it is installed here, else the player's client's. */
    private static justfatlard.pandorical.protocol.ClientModAboutC2S.@Nullable About factsOf(ServerPlayer player, String id) {
        var ours = ModCatalog.about(id);
        return ours != null ? ours : ClientMods.aboutOf(player, id);
    }

    private static ComponentDef hidden(ComponentDef def) {
        Map<String, String> props = new HashMap<>(def.props());
        props.put(ComponentType.PROP_VISIBLE, "false");
        return new ComponentDef(def.id(), def.type(), def.x(), def.y(), def.width(), def.height(), props, def.children());
    }

    /** Hides and moves the rows in place: rebuilding the screen on every key would fight the typing. */
    private void search(ServerPlayer player, String text) {
        String query = text == null ? "" : text.length() > 64 ? text.substring(0, 64) : text;
        searches.put(player.getUUID(), query);
        ListState state = lists.get(player.getUUID());
        String screenId = openScreens.get(player.getUUID());
        if (state == null || screenId == null || !screenId.equals(state.screenId())) return;
        Placed placed = place(state.rows(), query);
        List<ComponentUpdate> updates = new ArrayList<>();
        for (int g = 0; g < GROUP_HEADINGS.length; g++) {
            int y = placed.headY()[g];
            updates.add(new ComponentUpdate("head:" + g, y >= 0
                ? Map.of(ComponentType.PROP_VISIBLE, "true", ComponentType.PROP_Y, String.valueOf(y))
                : Map.of(ComponentType.PROP_VISIBLE, "false")));
        }
        for (int i = 0; i < state.rows().size(); i++) {
            Row row = state.rows().get(i);
            int y = placed.rowY()[i];
            for (int k = 0; k < row.ids().size(); k++) {
                updates.add(new ComponentUpdate(row.ids().get(k), y >= 0
                    ? Map.of(ComponentType.PROP_VISIBLE, "true", ComponentType.PROP_Y, String.valueOf(y + row.dys().get(k)))
                    : Map.of(ComponentType.PROP_VISIBLE, "false")));
            }
        }
        updates.add(new ComponentUpdate("mods", Map.of(
            "total_items", String.valueOf((placed.height() + LIST_ROW - 1) / LIST_ROW),
            "scroll_offset", "0",
            "show_scrollbar", String.valueOf(placed.height() > state.listH()))));
        listScroll.put(player.getUUID(), 0);
        PandoricalApi.screens().update(player, screenId, updates);
    }

    private final class Readme {
        private static final int GAP = 5;
        private static final int INDENT = 10;
        private final List<ComponentDef> out;
        private final Layout at;
        int y;
        int n;
        /** Width kept clear at the right of the text, for the Open buttons beside a line that links pages. */
        private int reserve;
        /** Where the text of a line with Open buttons began, below any space a heading leaves above it. */
        private int firstRow = -1;
        /** A page linked twice gets a second button, and each button its own id. */
        private final java.util.Set<String> ids = new java.util.HashSet<>();

        Readme(List<ComponentDef> out, Layout at) {
            this.out = out;
            this.at = at;
        }

        void text(int x, int y, String text, String color, int width) {
            out.add(new ComponentBuilder("r" + n++, ComponentType.TEXT)
                .bounds(x, y, width, LINE)
                .prop(ComponentType.PROP_TEXT, text)
                .prop(ComponentType.PROP_COLOR, color).build());
        }

        void fill(int x, int y, int width, int height, String color) {
            out.add(new ComponentBuilder("r" + n++, ComponentType.SPRITE)
                .bounds(x, y, width, height)
                .prop(ComponentType.PROP_COLOR, color).build());
        }

        private int lines(String text, String color, int indent) {
            int width = at.proseW() - reserve - indent;
            List<String> wrapped = Glyphs.wrap(text, width);
            if (reserve > 0 && firstRow < 0) firstRow = y;
            for (String line : wrapped) {
                text(indent, y, line, color, width);
                y += LINE;
            }
            return wrapped.size();
        }

        void paragraph(String text, String color, int indent) {
            lines(text, color, indent);
            y += GAP;
        }

        void heading(int level, String text) {
            boolean title = level <= 2;
            if (y > 0) y += title ? 8 : 6;
            lines(text, HEADING_COLOR, 0);
            if (title) {
                fill(0, y + 1, at.proseW(), 1, RULE_COLOR);
                y += 3;
            }
            y += 4;
        }

        void item(String marker, int level, String text) {
            int indent = Math.min(level, 4) * INDENT;
            int hang = Glyphs.width(marker) + 4;
            text(indent, y, marker, LABEL_COLOR, hang);
            if (text.isEmpty()) {
                y += LINE;
            } else {
                lines(text, LABEL_COLOR, indent + hang);
            }
            y += 2;
        }

        /**
         * Writes a line with an Open button beside it for each page it links, one under another down
         * its right edge, the text wrapped short of them.
         */
        void linked(List<String> pages, ModCatalog.Docs docs, Runnable write) {
            if (pages.isEmpty()) {
                write.run();
                return;
            }
            reserve = OPEN_W + GUTTER;
            firstRow = -1;
            int top = y;
            write.run();
            reserve = 0;
            int bottom = y;
            int at_y = firstRow < 0 ? top : firstRow;
            for (String file : pages) {
                ModCatalog.Page page = docs.page(file);
                String id = "doc:" + file;
                for (int k = 2; !ids.add(id); k++) id = "doc:" + file + "~" + k;
                out.add(new ComponentBuilder(id, ComponentType.BUTTON)
                    .bounds(at.proseW() - OPEN_W, at_y - 3, OPEN_W, LINE + 5)
                    .prop(ComponentType.PROP_LABEL, "Open")
                    .prop(ComponentType.PROP_TOOLTIP, page == null ? "The readme" : page.title()).build());
                at_y += LINE + 7;
            }
            y = Math.max(bottom, at_y - 2);
        }

        void quote(String text) {
            int top = y;
            lines(text, HINT_COLOR, 8);
            fill(1, top, 2, y - top - 1, QUOTE_BAR_COLOR);
            y += GAP;
        }

        void rule() {
            y += 4;
            fill(0, y, at.proseW(), 1, RULE_COLOR);
            y += 6;
        }

        void code(List<ModCatalog.Line> block) {
            List<String> cut = new ArrayList<>();
            for (ModCatalog.Line line : block) cut.addAll(Glyphs.cut(line.text(), at.proseW() - 8));
            int height = 4 + cut.size() * LINE + 2;
            fill(0, y, at.proseW(), height, CODE_BG_COLOR);
            int lineY = y + 4;
            for (String line : cut) {
                if (!line.isEmpty()) text(4, lineY, line, CODE_COLOR, at.proseW() - 8);
                lineY += LINE;
            }
            y += height + GAP;
        }
    }

    private static ComponentDef prose(String id, int y, String text, String color, Layout at) {
        return prose(id, y, text, color, at, 0);
    }

    /** @param indent how far in from the left, for a line that belongs under another */
    private static ComponentDef prose(String id, int y, String text, String color, Layout at, int indent) {
        return new ComponentBuilder(id, ComponentType.TEXT)
            .bounds(indent, y, at.proseW() - indent, LINE)
            .prop(ComponentType.PROP_TEXT, text)
            .prop(ComponentType.PROP_COLOR, color).build();
    }

    private void press(ServerPlayer player, String componentId, Map<String, String> data) {
        if (componentId == null) return;
        if (componentId.equals("mods") || componentId.equals("about")) {
            String scrolled = data.get("scroll_offset");
            if (scrolled != null) {
                try {
                    (componentId.equals("mods") ? listScroll : paneScroll).put(player.getUUID(), Integer.parseInt(scrolled));
                } catch (NumberFormatException ignored) {
                }
            }
            return;
        }
        // A row armed for a second press stays armed only until the next press of anything else
        if (!componentId.startsWith("rem:")) removals.forget(player.getUUID());
        if (componentId.equals("search")) {
            search(player, data.get("text"));
            return;
        }
        if (componentId.equals("configure")) {
            Shown was = shown.get(player.getUUID());
            if (was == null || was.mod() == null || !ClientMods.configurable(player, was.mod())) return;
            ServerPlayNetworking.send(player, new justfatlard.pandorical.protocol.OpenModConfigS2C(was.mod()));
            return;
        }
        if (componentId.equals("folder")) {
            if (ServerPlayNetworking.canSend(player, justfatlard.pandorical.protocol.OpenModsFolderS2C.TYPE)) {
                ServerPlayNetworking.send(player, new justfatlard.pandorical.protocol.OpenModsFolderS2C());
            }
            return;
        }
        if (componentId.startsWith("link:")) {
            // Looked up again for the page the server knows is open, never read off the press.
            Shown was = shown.get(player.getUUID());
            if (was == null || was.mod() == null) return;
            var facts = factsOf(player, was.mod());
            int index;
            try {
                index = Integer.parseInt(componentId.substring("link:".length()));
            } catch (NumberFormatException ignored) {
                return;
            }
            if (facts == null || index < 0 || index >= facts.links().size()) return;
            String url = facts.links().get(index).url();
            if (ServerPlayNetworking.canSend(player, justfatlard.pandorical.protocol.OpenLinkS2C.TYPE)) {
                ServerPlayNetworking.send(player, new justfatlard.pandorical.protocol.OpenLinkS2C(url));
            } else {
                try {
                    player.sendSystemMessage(net.minecraft.network.chat.Component.literal(url).withStyle(style -> style
                        .withUnderlined(true)
                        .withClickEvent(new net.minecraft.network.chat.ClickEvent.OpenUrl(java.net.URI.create(url)))));
                } catch (IllegalArgumentException ignored) {
                }
            }
            return;
        }
        if (componentId.startsWith("modfile:")) {
            String file = componentId.substring("modfile:".length());
            // Checked against what this client actually reported, so the screen cannot be talked
            // into naming a file the player never told us about.
            if (!reportedByClient(player, file)) return;
            ServerPlayNetworking.send(player,
                new justfatlard.pandorical.protocol.ClientModToggleS2C(file));
            return;
        }
        if (componentId.startsWith("page:")) {
            // Looked up again for the page the server knows is open, never read off the press.
            Shown was = shown.get(player.getUUID());
            if (was == null || was.mod() == null) return;
            int index;
            try {
                index = Integer.parseInt(componentId.substring("page:".length()));
            } catch (NumberFormatException ignored) {
                return;
            }
            ModPageApi.Button button = ModPages.INSTANCE.buttonFor(player, was.mod(), index);
            if (button == null) return;
            String id = openScreens.remove(player.getUUID());
            if (id != null) PandoricalApi.screens().close(player, id);
            ModPages.run(player, button);
            return;
        }
        if (componentId.startsWith("doc:") || componentId.equals("docback")) {
            Shown was = shown.get(player.getUUID());
            if (was == null || was.mod() == null) return;
            Trail trail = trails.get(player.getUUID());
            List<String> pages = new ArrayList<>(trail != null && trail.mod().equals(was.mod()) ? trail.pages() : List.of());
            if (componentId.equals("docback")) {
                if (!pages.isEmpty()) pages.remove(pages.size() - 1);
            } else {
                String file = pageNamed(componentId);
                // Only a page this mod packed: the press names it, the catalog says whether it is one.
                if (file.equals(ModCatalog.FRONT_PAGE)) pages.clear();
                else if (ModCatalog.docs(was.mod()).page(file) == null) return;
                else pages.add(file);
                if (pages.size() > MOST_TRAIL) pages.remove(0);
            }
            if (pages.isEmpty()) trails.remove(player.getUUID());
            else trails.put(player.getUUID(), new Trail(was.mod(), List.copyOf(pages)));
            paneScroll.remove(player.getUUID());
            open(player, was.mod(), "readme");
            return;
        }
        if (componentId.startsWith("addcmd:")) {
            if (!canAddToMenus(player)) return;
            // The client owns action menus, so it is the client that asks which one and adds it.
            String command = componentId.substring("addcmd:".length()).trim();
            if (command.startsWith("/")) command = command.substring(1);
            ServerPlayNetworking.send(player,
                new justfatlard.pandorical.protocol.AddToMenuS2C(command));
            return;
        }
        int colon = componentId.indexOf(':');
        if (colon < 0) return;
        String verb = componentId.substring(0, colon);
        if (verb.equals("sec")) {
            String section = componentId.substring(colon + 1);
            java.util.Set<String> mine = flipped.computeIfAbsent(player.getUUID(), u -> ConcurrentHashMap.newKeySet());
            if (!mine.remove(section)) mine.add(section);
            Shown was = shown.get(player.getUUID());
            if (was != null && was.mod() != null) makeRoom(player, was.mod(), section);
            reopen(player);
            return;
        }
        if (verb.equals("rsta")) {
            String rest = componentId.substring(colon + 1);
            int split = rest.indexOf(':');
            if (split < 0) return;
            String kind = rest.substring(0, split);
            String modId = rest.substring(split + 1);
            for (GroupImpl group : groupsFor(modId, player)) {
                if (!group.kind.name().toLowerCase(Locale.ROOT).equals(kind)) continue;
                for (SettingImpl<?> setting : group.shown(player)) {
                    if (setting.resettable() && setting.enabled(player) && setting.changed(player)) setting.reset(player);
                    refuse(player, setting.id(), null);
                }
            }
            renewFields(player);
            reopen(player);
            return;
        }
        if (verb.equals("txt") || verb.equals("num") || verb.equals("le") || verb.equals("la")) {
            typed(player, verb, componentId.substring(colon + 1), data.get("text"));
            return;
        }
        if (verb.equals("mod") || verb.equals("tab")) {
            // Opened over the old screen, not after closing it: vanilla recentres the cursor
            // between screens.
            Shown was = shown.get(player.getUUID());
            String mod = verb.equals("mod") ? componentId.substring(colon + 1) : was == null ? null : was.mod();
            String tab = verb.equals("tab") ? componentId.substring(colon + 1) : was == null ? null : was.tab();
            paneScroll.remove(player.getUUID());
            trails.remove(player.getUUID());
            open(player, mod, tab);
            return;
        }
        if (verb.equals("key")) {
            int slot;
            try {
                slot = Integer.parseInt(componentId.substring(colon + 1));
            } catch (NumberFormatException ignored) {
                return;
            }
            Integer waiting = rebinding.get(player.getUUID());
            boolean cancel = waiting != null && waiting == slot;
            if (cancel) rebinding.remove(player.getUUID());
            else rebinding.put(player.getUUID(), slot);
            PandoricalApi.keybindsImpl().requestRebind(player, cancel ? -1 : slot);
            Shown was = shown.get(player.getUUID());
            open(player, was == null ? null : was.mod(), was == null ? null : was.tab());
            return;
        }
        String rest = componentId.substring(colon + 1);
        String entry = null;
        if (verb.equals("rem") || verb.equals("lr")) {
            // rem:<mod>:<key>:<entry>, and the entry may have colons of its own.
            int key = rest.indexOf(':');
            int end = key < 0 ? -1 : rest.indexOf(':', key + 1);
            if (end < 0) return;
            entry = rest.substring(end + 1);
            rest = rest.substring(0, end);
        }
        SettingImpl<?> setting = byId.get(rest);
        if (setting == null) return;
        if (setting.group.server && !isOp(player)) return;
        if (!setting.visible(player)) return;

        if (!setting.enabled(player)) return;

        switch (verb) {
            case "set" -> setting.cycle(player, rightClicked(data) ? -1 : 1);
            case "inc" -> setting.cycle(player, 1);
            case "dec" -> setting.cycle(player, -1);
            case "rem" -> {
                if (!(setting instanceof ListImpl list)) return;
                list.pressed(player, entry);
            }
            case "rst" -> {
                setting.reset(player);
                refuse(player, setting.id(), null);
                renewFields(player);
                reopen(player);
                return;
            }
            case "lp" -> {
                if (!(setting instanceof StringsImpl strings)) return;
                Map<String, String> mine = drafts.get(player.getUUID());
                String draft = mine == null ? null : mine.remove(setting.id());
                if (draft == null || draft.isBlank()) return;
                List<String> grown = new ArrayList<>(strings.get(player));
                grown.add(draft.strip());
                refuse(player, setting.id(), strings.offer(player, grown, true));
                renewFields(player);
                reopen(player);
                return;
            }
            case "lr" -> {
                if (!(setting instanceof StringsImpl strings) || entry == null) return;
                int index;
                try { index = Integer.parseInt(entry); } catch (NumberFormatException e) { return; }
                List<String> shrunk = new ArrayList<>(strings.get(player));
                if (index < 0 || index >= shrunk.size()) return;
                shrunk.remove(index);
                refuse(player, setting.id(), strings.offer(player, shrunk, true));
                renewFields(player);
                reopen(player);
                return;
            }
            default -> { return; }
        }
        String screenId = openScreens.get(player.getUUID());
        if (screenId == null) return;
        if (setting.group.conditional() || setting instanceof ListImpl) {
            // A setting may have appeared or gone, so the page is laid out again.
            Shown was = shown.get(player.getUUID());
            open(player, was == null ? null : was.mod(), was == null ? null : was.tab());
        } else {
            PandoricalApi.screens().update(player, screenId, setting.relabel(player));
        }
    }

    /**
     * Something typed into one of a setting's fields: {@code rest} is the field's generation, the
     * setting's id and, for a list entry, its index.
     *
     * <p>A value that will do is stored as it is typed, the way a toggle is stored as it is pressed.
     * One that will not is left unstored with the reason under the setting; the page is rebuilt
     * only when that reason appears, changes or goes, and the client keeps the field's text and
     * focus across the rebuild.
     */
    private void typed(ServerPlayer player, String verb, String rest, @Nullable String text) {
        if (text == null) return;
        int split = rest.indexOf(':');
        if (split < 0) return;
        String idAndIndex = rest.substring(split + 1);
        Integer index = null;
        if (verb.equals("le")) {
            int last = idAndIndex.lastIndexOf(':');
            if (last < 0) return;
            try { index = Integer.parseInt(idAndIndex.substring(last + 1)); } catch (NumberFormatException e) { return; }
            idAndIndex = idAndIndex.substring(0, last);
        }
        SettingImpl<?> setting = byId.get(idAndIndex);
        if (setting == null || !setting.visible(player) || !setting.enabled(player)) return;
        if (setting.group.server && !isOp(player)) return;

        if (verb.equals("la")) {
            drafts.computeIfAbsent(player.getUUID(), u -> new ConcurrentHashMap<>()).put(setting.id(), text);
            return;
        }
        String why;
        if (verb.equals("le")) {
            if (!(setting instanceof StringsImpl strings)) return;
            List<String> edited = new ArrayList<>(strings.get(player));
            if (index < 0 || index >= edited.size()) return;
            edited.set(index, text.strip());
            why = text.isBlank() ? "An entry cannot be empty; Remove takes it off" : strings.offer(player, edited, false);
        } else {
            why = setting.offerTyped(player, text);
        }
        boolean moved = refuse(player, setting.id(), why);
        String screenId = openScreens.get(player.getUUID());
        if (screenId == null) return;
        if (moved || setting.group.conditional()) {
            reopen(player);
        } else if (why == null) {
            PandoricalApi.screens().update(player, screenId, setting.afterTyping(player));
        }
    }

    /** GLFW's right button. A choice steps back on it, so a long list is never a full lap away. */
    private static boolean rightClicked(Map<String, String> data) {
        return "1".equals(data.get("button"));
    }

    /** A heading on a mod's page; the settings after it are under it until the next. */
    public record SectionMark(String id, String title, @Nullable String description, boolean collapsed) {}

    /** A paragraph on a mod's page, between settings. */
    public record NoteMark(String text) {}

    public final class GroupImpl implements Group {
        public final String modId;
        public final String modName;
        public final Kind kind;
        public final boolean server;
        public final List<SettingImpl<?>> settings = new ArrayList<>();
        /** The page in order: settings, {@link SectionMark}s and {@link NoteMark}s. */
        public final List<Object> items = new ArrayList<>();
        private @Nullable SectionMark section;
        private int sections;

        GroupImpl(String modId, String modName, Kind kind) {
            this.modId = modId;
            this.modName = modName;
            this.kind = kind;
            this.server = kind == Kind.SERVER;
        }

        private <T> SettingImpl<T> add(SettingImpl<T> setting) {
            settings.add(setting);
            place(setting);
            setting.section = section;
            byId.put(setting.id(), setting);
            return setting;
        }

        @Override
        public Group section(String title, String description, boolean collapsed) {
            section = new SectionMark(modId + ":" + kind.name().toLowerCase(Locale.ROOT) + ":" + sections++,
                title, description == null || description.isBlank() ? null : description, collapsed);
            items.add(section);
            return this;
        }

        @Override
        public Group note(String text) {
            place(new NoteMark(text));
            return this;
        }

        /**
         * The section open on this handle, for {@link #resume} to open again: for settings declared
         * after init, where the declaration that made the section has long since closed it.
         */
        public @Nullable SectionMark openSection() {
            return section;
        }

        /** Declarations from here on go at the end of {@code mark}, which this group declared earlier. */
        public Group resume(SectionMark mark) {
            if (!items.contains(mark)) throw new IllegalArgumentException("Section " + mark.title() + " is not on " + modId + "'s page");
            section = mark;
            return this;
        }

        /**
         * In order at the end of the open section, before the heading after it; outside one, above
         * the page's first heading.
         */
        private void place(Object item) {
            int from = section == null ? 0 : items.indexOf(section) + 1;
            for (int i = from; i < items.size(); i++) {
                if (items.get(i) instanceof SectionMark) {
                    items.add(i, item);
                    return;
                }
            }
            items.add(item);
        }

        /** Whether a section has anything this player would see, so an empty one draws no heading. */
        boolean anyShown(ServerPlayer player, SectionMark mark) {
            for (SettingImpl<?> setting : settings) {
                if (setting.section == mark && setting.visible(player)) return true;
            }
            return false;
        }

        boolean anyChanged(ServerPlayer player) {
            for (SettingImpl<?> setting : shown(player)) {
                if (setting.resettable() && setting.enabled(player) && setting.changed(player)) return true;
            }
            return false;
        }

        List<SettingImpl<?>> shown(ServerPlayer player) {
            List<SettingImpl<?>> out = new ArrayList<>();
            for (SettingImpl<?> setting : settings) {
                if (setting.visible(player)) out.add(setting);
            }
            return out;
        }

        boolean conditional() {
            for (SettingImpl<?> setting : settings) {
                if (!setting.conditions.isEmpty() || !setting.enabledConditions.isEmpty()) return true;
            }
            return false;
        }

        @Override
        public Setting<Boolean> toggle(String key, String label, boolean fallback) {
            return add(new SettingImpl<>(this, key, label, fallback) {
                @Override String encode(Boolean v) { return String.valueOf(v); }
                @Override Boolean decode(String s) { return Boolean.parseBoolean(s); }
                @Override String display(Boolean v) { return v ? "pandorical.settings.on" : "pandorical.settings.off"; }
                @Override boolean displayIsKey() { return true; }
                @Override Boolean next(Boolean v, int direction) { return !v; }
                @Override public Boolean parse(String s) {
                    return switch (s.toLowerCase(Locale.ROOT)) {
                        case "true", "on" -> true;
                        case "false", "off" -> false;
                        default -> null;
                    };
                }
                @Override String accepts() { return "on or off"; }
                @Override void addField(SimpleForm form, ServerPlayer player) { form.toggle(id(), label, get(player)); }
            });
        }

        @Override
        public Setting<String> choice(String key, String label, Map<String, String> options, String fallback) {
            return choice(key, label, options, fallback, null);
        }

        @Override
        public Setting<String> choice(String key, String label, Map<String, String> options, String fallback,
                Function<String, String> preview) {
            Map<String, String> ordered = new LinkedHashMap<>(options);
            List<String> ids = new ArrayList<>(ordered.keySet());
            return add(new SettingImpl<>(this, key, label, fallback) {
                @Override String encode(String v) { return v; }
                @Override String decode(String s) { return ordered.containsKey(s) ? s : fallback; }
                @Override String display(String v) { return ordered.getOrDefault(v, v); }
                @Override Function<String, String> preview() { return preview; }
                @Override int controlWidth(int most) {
                    int widest = 0;
                    for (String label : ordered.values()) widest = Math.max(widest, Glyphs.width(label));
                    int room = widest + 12 + (preview == null ? 0 : PREVIEW + 4);
                    return Math.clamp(room, CONTROL_W, most);
                }
                @Override String next(String v, int direction) {
                    int at = ids.indexOf(v);
                    return ids.get(Math.floorMod(at + direction, ids.size()));
                }
                @Override public String parse(String s) { return ordered.containsKey(s) ? s : null; }
                @Override String accepts() { return String.join(", ", ids); }
                @Override void addField(SimpleForm form, ServerPlayer player) { form.choice(id(), label, ordered, get(player)); }
            });
        }

        @Override
        public Setting<String> list(String key, String label, Function<ServerPlayer, Map<String, String>> entries,
                BiConsumer<ServerPlayer, String> remove) {
            return add(new ListImpl(this, key, label, entries, remove, null));
        }

        @Override
        public Setting<String> list(String key, String label, Function<ServerPlayer, Map<String, String>> entries,
                BiConsumer<ServerPlayer, String> remove, String confirm) {
            return add(new ListImpl(this, key, label, entries, remove, confirm));
        }

        @Override
        public Setting<Integer> number(String key, String label, int min, int max, int step, int fallback) {
            return add(new SettingImpl<>(this, key, label, fallback) {
                @Override String encode(Integer v) { return String.valueOf(v); }
                @Override Integer decode(String s) {
                    try { return Math.clamp(Integer.parseInt(s), min, max); } catch (NumberFormatException e) { return fallback; }
                }
                @Override String display(Integer v) { return String.valueOf(v); }
                @Override Integer next(Integer v, int direction) { return Math.clamp(v + direction * step, min, max); }
                @Override boolean stepped() { return true; }
                @Override public Integer parse(String s) {
                    try { return Math.clamp(Integer.parseInt(s), min, max); } catch (NumberFormatException e) { return null; }
                }
                @Override String accepts() { return "a number from " + min + " to " + max; }
                @Override void addField(SimpleForm form, ServerPlayer player) { form.number(id(), label, min, max, step, get(player)); }
            });
        }

        @Override
        public Setting<Double> decimal(String key, String label, double min, double max, double step, double fallback) {
            int places = Math.max(0, java.math.BigDecimal.valueOf(step).stripTrailingZeros().scale());
            return add(new SettingImpl<>(this, key, label, fallback) {
                /** On the step from {@code min}, so repeated presses never drift off it. */
                private double snap(double v) {
                    double stepped = min + Math.round((v - min) / step) * step;
                    return Math.clamp(java.math.BigDecimal.valueOf(stepped).setScale(places, java.math.RoundingMode.HALF_UP).doubleValue(), min, max);
                }
                @Override String encode(Double v) { return display(v); }
                @Override Double decode(String s) {
                    try { return snap(Double.parseDouble(s)); } catch (NumberFormatException e) { return fallback; }
                }
                @Override String display(Double v) { return String.format(Locale.ROOT, "%." + places + "f", v); }
                @Override Double next(Double v, int direction) { return snap(v + direction * step); }
                @Override boolean stepped() { return true; }
                @Override public Double parse(String s) {
                    try {
                        double v = Double.parseDouble(s.strip());
                        return Double.isFinite(v) ? snap(v) : null;
                    } catch (NumberFormatException e) { return null; }
                }
                @Override String accepts() { return "a number from " + display(min) + " to " + display(max); }
                @Override void addField(SimpleForm form, ServerPlayer player) { form.decimal(id(), label, min, max, step, get(player)); }
            });
        }

        @Override
        public Setting<String> text(String key, String label, int maxLength, String fallback) {
            return add(new SettingImpl<>(this, key, label, fallback) {
                @Override String encode(String v) { return v; }
                @Override String decode(String s) { return s.length() > maxLength ? s.substring(0, maxLength) : s; }
                @Override String display(String v) { return v; }
                @Override String next(String v, int direction) { return v; }
                @Override void cycle(ServerPlayer player, int direction) {}
                @Override public String parse(String s) { return s.length() <= maxLength ? s : null; }
                @Override String accepts() { return "text of up to " + maxLength + " characters"; }
                @Override int controlWidth(int most) { return Math.clamp(most * 3 / 5, CONTROL_W, most); }
                @Override void addField(SimpleForm form, ServerPlayer player) { form.text(id(), label, get(player), maxLength); }
                @Override List<ComponentDef> controls(ServerPlayer player, int right, int y, int width) {
                    return List.of(field("txt", player, right - width, y, width, get(player), maxLength));
                }
                @Override List<ComponentUpdate> fieldUpdates(ServerPlayer player) { return List.of(); }
            });
        }

        @Override
        public Setting<Integer> color(String key, String label, boolean alpha, int fallback) {
            int opaque = alpha ? fallback : fallback | 0xFF000000;
            return add(new SettingImpl<>(this, key, label, opaque) {
                @Override String encode(Integer v) { return display(v); }
                @Override Integer decode(String s) {
                    Integer v = parse(s);
                    return v == null ? opaque : v;
                }
                @Override String display(Integer v) { return Colors.format(v, alpha); }
                @Override Integer next(Integer v, int direction) { return v; }
                @Override void cycle(ServerPlayer player, int direction) {}
                @Override public Integer parse(String s) { return Colors.parse(s, alpha); }
                @Override String accepts() { return alpha ? "a colour as #AARRGGBB or #RRGGBB" : "a colour as #RRGGBB"; }
                @Override void addField(SimpleForm form, ServerPlayer player) { form.text(id(), label, display(get(player)), 9); }
                @Override List<ComponentDef> controls(ServerPlayer player, int right, int y, int width) {
                    int left = right - width;
                    return List.of(
                        new ComponentBuilder("sw:" + id(), ComponentType.SPRITE)
                            .bounds(left, y + 1, 18, 18)
                            .prop(ComponentType.PROP_COLOR, String.format(Locale.ROOT, "#%08X", get(player))).build(),
                        field("txt", player, left + 22, y, width - 22, display(get(player)), 9));
                }
                @Override List<ComponentUpdate> fieldUpdates(ServerPlayer player) {
                    return List.of(new ComponentUpdate("sw:" + id(),
                        Map.of(ComponentType.PROP_COLOR, String.format(Locale.ROOT, "#%08X", get(player)))));
                }
            });
        }

        @Override
        public Setting<List<String>> strings(String key, String label, int maxLength, List<String> fallback) {
            return add(new StringsImpl(this, key, label, maxLength, List.copyOf(fallback)));
        }
    }

    public abstract class SettingImpl<T> implements Setting<T> {
        final GroupImpl group;
        final String key;
        final String label;
        final T fallback;
        String description;
        private Function<ServerPlayer, T> getter;
        private BiConsumer<ServerPlayer, T> setter;
        private final List<BiConsumer<ServerPlayer, T>> listeners = new ArrayList<>();
        final List<Predicate<ServerPlayer>> conditions = new ArrayList<>();
        final List<Predicate<ServerPlayer>> enabledConditions = new ArrayList<>();
        private final List<Function<T, String>> checks = new ArrayList<>();
        boolean restart;
        @Nullable SectionMark section;

        SettingImpl(GroupImpl group, String key, String label, T fallback) {
            this.group = group;
            this.key = key;
            this.label = label;
            this.fallback = fallback;
        }

        public String id() {
            return group.modId + ":" + key;
        }

        public String label() {
            return label;
        }

        /** The heading this setting sits under on its page, or null above the first. */
        public @Nullable String sectionTitle() {
            return section == null ? null : section.title();
        }

        abstract String encode(T value);
        abstract T decode(String stored);
        /** What the control says for this value: text, or a lang key when {@link #displayIsKey()}. */
        abstract String display(T value);
        abstract T next(T value, int direction);

        boolean displayIsKey() { return false; }
        boolean stepped() { return false; }

        /** Up to {@code most}; the client shrinks a label that still does not fit. */
        int controlWidth(int most) { return CONTROL_W; }

        /** The texture for a value, for a setting whose options are shapes; null for words. */
        Function<String, String> preview() { return null; }

        /** A value typed at a command, or null if it is not one this setting takes. */
        public T parse(String typed) {
            return decode(typed);
        }

        /** What {@link #parse} takes, for a player who typed something else; empty for nothing to list. */
        String accepts() {
            return "";
        }

        /** This setting as a form field; a kind with no field (a list) adds nothing. */
        void addField(SimpleForm form, ServerPlayer player) {}

        /** What a form's answer did to this setting. */
        enum Answered { CHANGED, UNCHANGED, REFUSED }

        /** A value a form sent back, read as a typed one would be; stored only when it changed. */
        Answered answer(ServerPlayer player, String value) {
            T parsed = parseFor(player, value);
            if (parsed == null || problem(parsed) != null) return Answered.REFUSED;
            if (parsed.equals(get(player))) return Answered.UNCHANGED;
            offer(player, parsed, true);
            return Answered.CHANGED;
        }

        public String shown(ServerPlayer player) {
            T value = get(player);
            return displayIsKey() ? encode(value) : display(value);
        }

        @Override
        public T get(ServerPlayer player) {
            if (getter != null) return getter.apply(player);
            String stored = group.server
                ? ServerSettings.get(player.level().getServer()).get(id())
                : PlayerSettings.get(player.level().getServer()).get(player.getUUID(), id());
            return stored == null ? fallback : decode(stored);
        }

        @Override
        public T get(net.minecraft.server.MinecraftServer server) {
            if (!group.server || getter != null) {
                throw new UnsupportedOperationException(id() + " is answered per player, not by the server");
            }
            String stored = ServerSettings.get(server).get(id());
            return stored == null ? fallback : decode(stored);
        }

        @Override
        public void set(ServerPlayer player, T value) {
            if (setter != null) {
                setter.accept(player, value);
            } else if (group.server) {
                ServerSettings.get(player.level().getServer()).put(id(), encode(value));
            } else {
                PlayerSettings.get(player.level().getServer()).put(player.getUUID(), id(), encode(value));
            }
            changed(player, value);
        }

        void changed(ServerPlayer player, T value) {
            for (BiConsumer<ServerPlayer, T> listener : listeners) listener.accept(player, value);
        }

        void cycle(ServerPlayer player, int direction) {
            offer(player, next(get(player), direction), true);
        }

        @Override
        public Setting<T> onChange(BiConsumer<ServerPlayer, T> listener) {
            listeners.add(listener);
            return this;
        }

        @Override
        public Setting<T> describe(String description) {
            this.description = description;
            return this;
        }

        @Override
        public Setting<T> backedBy(Function<ServerPlayer, T> getter, BiConsumer<ServerPlayer, T> setter) {
            this.getter = getter;
            this.setter = setter;
            return this;
        }

        @Override
        public Setting<T> shownWhen(Predicate<ServerPlayer> condition) {
            conditions.add(condition);
            return this;
        }

        @Override
        public Setting<T> shownWith(String modId) {
            boolean loaded = FabricLoader.getInstance().isModLoaded(modId);
            return shownWhen(player -> loaded);
        }

        @Override
        public <V> Setting<T> shownWhen(Setting<V> other, V value) {
            return shownWhen(player -> Objects.equals(other.get(player), value));
        }

        public boolean visible(ServerPlayer player) {
            for (Predicate<ServerPlayer> condition : conditions) {
                if (!condition.test(player)) return false;
            }
            return true;
        }

        public boolean enabled(ServerPlayer player) {
            for (Predicate<ServerPlayer> condition : enabledConditions) {
                if (!condition.test(player)) return false;
            }
            return true;
        }

        @Override
        public Setting<T> enabledWhen(Predicate<ServerPlayer> condition) {
            enabledConditions.add(condition);
            return this;
        }

        @Override
        public <V> Setting<T> enabledWhen(Setting<V> other, V value) {
            return enabledWhen(player -> Objects.equals(other.get(player), value));
        }

        @Override
        public Setting<T> check(Function<T, String> problem) {
            checks.add(problem);
            return this;
        }

        @Override
        public Setting<T> requiresRestart() {
            restart = true;
            return this;
        }

        @Override
        public T fallback() {
            return fallback;
        }

        private boolean hasDefault = true;

        /** For a setting whose declared value is not a default, such as a client's that gave none. */
        void withoutDefault() {
            hasDefault = false;
        }

        /** Whether a reset means anything for this kind; a list the player only prunes has no default to go back to. */
        boolean resettable() {
            return hasDefault;
        }

        boolean changed(ServerPlayer player) {
            return !Objects.equals(get(player), fallback);
        }

        /** Why a player may not give this value, or null when it will do. */
        public @Nullable String problem(T value) {
            for (Function<T, String> check : checks) {
                String why = check.apply(value);
                if (why != null && !why.isBlank()) return why;
            }
            return null;
        }

        /**
         * A value a player gave, stored unless a check refuses it.
         *
         * @param announce whether to say a restart is needed, which a field being typed into leaves
         *        to the line on the page rather than repeating at every key
         * @return why it was refused, or null when it was stored
         */
        @Nullable String offer(ServerPlayer player, T value, boolean announce) {
            String why = problem(value);
            if (why != null) return why;
            boolean changing = !Objects.equals(get(player), value);
            set(player, value);
            if (changing && announce && restart) {
                player.sendSystemMessage(net.minecraft.network.chat.Component.literal(label + ": " + restartLine(player)));
            }
            return null;
        }

        /** What a player typed into this setting's field, read and offered; why it will not do, or null. */
        @Nullable String offerTyped(ServerPlayer player, String typed) {
            T parsed = parse(typed);
            if (parsed == null) return accepts().isEmpty() ? "That will not do" : "Takes " + accepts();
            return offer(player, parsed, false);
        }

        /** A value typed at the command, which for a list may be an edit of what is there. */
        public @Nullable T parseFor(ServerPlayer player, String typed) {
            return parse(typed);
        }

        String restartLine(ServerPlayer player) {
            return SettingsRegistry.restartLine(group.kind, player.level().getServer().isDedicatedServer());
        }

        /** A text field for this setting, its id carrying the page's field generation. */
        ComponentDef field(String verb, ServerPlayer player, int x, int y, int width, String value, int maxLength) {
            return new ComponentBuilder(verb + ":" + generation(player) + ":" + id(), ComponentType.TEXT_INPUT)
                .bounds(x, y + 2, width, 16)
                .prop(ComponentType.PROP_VALUE, value)
                .prop(ComponentType.PROP_MAX_LENGTH, String.valueOf(maxLength)).build();
        }

        /** What else on the page follows a value just typed: the reset button, and a colour's swatch. */
        List<ComponentUpdate> afterTyping(ServerPlayer player) {
            List<ComponentUpdate> out = new ArrayList<>(fieldUpdates(player));
            if (resettable()) out.add(resetUpdate(player));
            return out;
        }

        /** Updates for the parts of a typed kind's control that are not the field itself. */
        List<ComponentUpdate> fieldUpdates(ServerPlayer player) {
            return List.of();
        }

        ComponentUpdate resetUpdate(ServerPlayer player) {
            return new ComponentUpdate("rst:" + id(), Map.of(ComponentType.PROP_VISIBLE, String.valueOf(changed(player) && enabled(player))));
        }

        /** Lines under the label: the description, then that it needs a restart. */
        List<String> hints(ServerPlayer player, int width) {
            List<String> out = new ArrayList<>();
            if (description != null) out.addAll(Glyphs.wrap(description, width));
            if (restart) out.addAll(Glyphs.wrap("Needs a restart: " + restartLine(player), width));
            return out;
        }

        /** A control the player cannot use while {@link #enabledWhen} does not hold. */
        List<ComponentDef> disabled(List<ComponentDef> controls) {
            List<ComponentDef> out = new ArrayList<>();
            for (ComponentDef def : controls) {
                Map<String, String> props = new HashMap<>(def.props());
                if (def.type().equals(ComponentType.BUTTON)) props.put(ComponentType.PROP_ENABLED, "false");
                if (def.type().equals(ComponentType.TEXT_INPUT)) props.put("editable", "false");
                out.add(new ComponentDef(def.id(), def.type(), def.x(), def.y(), def.width(), def.height(), props, def.children()));
            }
            return out;
        }

        private Map<String, String> labelProps(ServerPlayer player) {
            String shown = display(get(player));
            return Map.of(displayIsKey() ? ComponentType.PROP_LABEL_KEY : ComponentType.PROP_LABEL, shown);
        }

        /** Panel-relative from {@code y}; returns their height. */
        int rows(ServerPlayer player, List<ComponentDef> out, Layout at, int y) {
            int controlW = controlWidth(at.mostControlW() - (resettable() ? RESET_W + 2 : 0));
            int right = at.paneW - 10;
            int labelW = at.labelW(controlW) - (resettable() ? RESET_W + 2 : 0);
            List<String> labelLines = Glyphs.wrap(label, labelW);
            List<String> hint = hints(player, labelW);
            String refused = refusalOf(player, id());
            List<String> error = refused == null ? List.of() : Glyphs.wrap(refused, labelW);
            int lines = labelLines.size() + hint.size() + error.size();
            int textY = lines == 1 ? y + 6 : y + 1;
            for (int i = 0; i < lines; i++) {
                boolean isLabel = i < labelLines.size();
                boolean isHint = !isLabel && i < labelLines.size() + hint.size();
                String text = isLabel ? labelLines.get(i) : isHint ? hint.get(i - labelLines.size())
                    : error.get(i - labelLines.size() - hint.size());
                out.add(new ComponentBuilder((isLabel ? "label:" : isHint ? "hint:" : "err:") + id() + ":" + i, ComponentType.TEXT)
                    .bounds(0, textY + i * LINE, labelW, LINE)
                    .prop(ComponentType.PROP_TEXT, text)
                    .prop(ComponentType.PROP_COLOR, isLabel ? LABEL_COLOR : isHint ? HINT_COLOR : OPS_COLOR).build());
            }
            List<ComponentDef> controls = controls(player, right, y, controlW);
            out.addAll(enabled(player) ? controls : disabled(controls));
            if (resettable()) out.add(resetButton(player, right - controlW - RESET_W - 2, y));
            return Math.max(ROW, 1 + lines * LINE + 3);
        }

        ComponentDef resetButton(ServerPlayer player, int x, int y) {
            return new ComponentBuilder("rst:" + id(), ComponentType.BUTTON)
                .bounds(x, y, RESET_W, 20)
                .prop(ComponentType.PROP_LABEL, "\u21BA")
                .prop(ComponentType.PROP_TOOLTIP, "Back to the default: " + defaultShown())
                .prop(ComponentType.PROP_VISIBLE, String.valueOf(changed(player) && enabled(player))).build();
        }

        /** The default as words, for the reset button's tooltip. */
        String defaultShown() {
            if (displayIsKey()) {
                return net.minecraft.locale.Language.getInstance().getOrDefault(display(fallback));
            }
            String shown = display(fallback);
            return shown.isEmpty() ? "empty" : shown;
        }

        /** Panel-relative, the control's right edge at {@code right}. */
        List<ComponentDef> controls(ServerPlayer player, int right, int y, int width) {
            List<ComponentDef> out = new ArrayList<>();
            if (stepped()) {
                out.add(new ComponentBuilder("dec:" + id(), ComponentType.BUTTON)
                    .bounds(right - CONTROL_W, y, 20, 20).prop(ComponentType.PROP_LABEL, "-").build());
                out.add(field("num", player, right - CONTROL_W + 22, y, CONTROL_W - 44, display(get(player)), 24));
                out.add(new ComponentBuilder("inc:" + id(), ComponentType.BUTTON)
                    .bounds(right - 20, y, 20, 20).prop(ComponentType.PROP_LABEL, "+").build());
            } else if (preview() != null) {
                String texture = preview().apply(get(player) == null ? null : String.valueOf(get(player)));
                out.add(new ComponentBuilder("shape:" + id(), ComponentType.SPRITE)
                    .bounds(right - width, y + 2, PREVIEW, PREVIEW)
                    .prop(ComponentType.PROP_TEXTURE, texture == null ? "" : texture).build());
                out.add(new ComponentBuilder("set:" + id(), ComponentType.BUTTON)
                    .bounds(right - width + PREVIEW + 4, y, width - PREVIEW - 4, 20)
                    .props(labelProps(player)).build());
            } else {
                out.add(new ComponentBuilder("set:" + id(), ComponentType.BUTTON)
                    .bounds(right - width, y, width, 20).props(labelProps(player)).build());
            }
            return out;
        }

        List<ComponentUpdate> relabel(ServerPlayer player) {
            List<ComponentUpdate> out = new ArrayList<>();
            if (resettable()) out.add(resetUpdate(player));
            if (stepped()) {
                out.add(new ComponentUpdate("num:" + generation(player) + ":" + id(), Map.of(ComponentType.PROP_VALUE, display(get(player)))));
                return out;
            }
            out.add(new ComponentUpdate("set:" + id(), labelProps(player)));
            if (preview() == null) return out;
            String texture = preview().apply(get(player) == null ? null : String.valueOf(get(player)));
            out.add(new ComponentUpdate("shape:" + id(),
                Map.of(ComponentType.PROP_TEXTURE, texture == null ? "" : texture)));
            return out;
        }
    }

    /** A list the player prunes: {@code set} with an entry's id removes that entry. */
    public final class ListImpl extends SettingImpl<String> {
        private static final int REMOVE_W = 56;
        private static final int ENTRY_ROW = 22;
        private final Function<ServerPlayer, Map<String, String>> entries;
        private final BiConsumer<ServerPlayer, String> remove;
        /** What an armed row's button reads; null for a list whose button acts at once. */
        private final @Nullable String confirm;

        ListImpl(GroupImpl group, String key, String label, Function<ServerPlayer, Map<String, String>> entries,
                BiConsumer<ServerPlayer, String> remove, @Nullable String confirm) {
            super(group, key, label, "");
            this.entries = entries;
            this.remove = remove;
            this.confirm = confirm;
        }

        /** A press of a row's button: whether it removed the entry, or only armed it. */
        void pressed(ServerPlayer player, String entry) {
            if (confirm != null && !removals.press(player.getUUID(), id() + ":" + entry)) return;
            set(player, entry);
        }

        @Override String encode(String v) { return v; }
        @Override String decode(String s) { return s; }
        @Override String display(String v) { return v; }
        @Override String next(String v, int direction) { return v; }

        @Override
        public String get(ServerPlayer player) {
            return String.join(", ", entries.apply(player).keySet());
        }

        /** Entry id to what the player sees. */
        Map<String, String> entries(ServerPlayer player) {
            return entries.apply(player);
        }

        @Override
        public void set(ServerPlayer player, String entry) {
            if (entry == null || !entries.apply(player).containsKey(entry)) return;
            remove.accept(player, entry);
            changed(player, entry);
        }

        @Override
        public String parse(String typed) {
            return typed.isEmpty() ? null : typed;
        }

        @Override
        void cycle(ServerPlayer player, int direction) {}

        @Override
        boolean resettable() {
            return false;
        }

        @Override
        int rows(ServerPlayer player, List<ComponentDef> out, Layout at, int y) {
            int top = y;
            int wide = at.proseW();
            for (String line : Glyphs.wrap(label, wide)) {
                out.add(new ComponentBuilder("label:" + id() + ":" + (y - top), ComponentType.TEXT)
                    .bounds(0, y + 1, wide, LINE)
                    .prop(ComponentType.PROP_TEXT, line)
                    .prop(ComponentType.PROP_COLOR, LABEL_COLOR).build());
                y += LINE;
            }
            if (description != null) {
                for (String line : Glyphs.wrap(description, wide)) {
                    out.add(new ComponentBuilder("hint:" + id() + ":" + (y - top), ComponentType.TEXT)
                        .bounds(0, y + 1, wide, LINE)
                        .prop(ComponentType.PROP_TEXT, line)
                        .prop(ComponentType.PROP_COLOR, HINT_COLOR).build());
                    y += LINE;
                }
            }
            y += 3;
            Map<String, String> shown = entries.apply(player);
            if (shown.isEmpty()) {
                out.add(new ComponentBuilder("empty:" + id(), ComponentType.TEXT)
                    .bounds(INDENT, y + 1, wide - INDENT, LINE)
                    .prop(ComponentType.PROP_TEXT, "Nothing here.")
                    .prop(ComponentType.PROP_COLOR, HINT_COLOR).build());
                y += LINE + 3;
                return y - top;
            }
            int right = at.paneW - 10;
            int nameW = right - REMOVE_W - 6 - INDENT;
            for (Map.Entry<String, String> entry : shown.entrySet()) {
                out.add(new ComponentBuilder("entry:" + id() + ":" + entry.getKey(), ComponentType.TEXT)
                    .bounds(INDENT, y + 6, nameW, LINE)
                    .prop(ComponentType.PROP_TEXT, Glyphs.clip(entry.getValue(), nameW))
                    .prop(ComponentType.PROP_COLOR, LABEL_COLOR).build());
                ComponentBuilder button = new ComponentBuilder("rem:" + id() + ":" + entry.getKey(), ComponentType.BUTTON)
                    .bounds(right - REMOVE_W, y, REMOVE_W, 20);
                if (confirm != null && removals.armed(player.getUUID(), id() + ":" + entry.getKey())) {
                    button.prop(ComponentType.PROP_LABEL, confirm);
                } else {
                    button.prop(ComponentType.PROP_LABEL_KEY, "pandorical.settings.remove");
                }
                out.add(button.build());
                y += ENTRY_ROW;
            }
            return y - top + 2;
        }
    }

    /**
     * Entries the player adds, edits and removes. Stored as a JSON array, so an entry may hold any
     * character a player can type, commas included.
     */
    public final class StringsImpl extends SettingImpl<List<String>> {
        private static final com.google.gson.Gson GSON = new com.google.gson.Gson();
        private static final int REMOVE_W = 56;
        private static final int ADD_W = 40;
        private static final int ENTRY_ROW = 20;
        final int maxLength;

        StringsImpl(GroupImpl group, String key, String label, int maxLength, List<String> fallback) {
            super(group, key, label, fallback);
            this.maxLength = maxLength;
        }

        @Override String encode(List<String> v) { return GSON.toJson(v); }

        @Override List<String> decode(String s) {
            try {
                String[] read = GSON.fromJson(s, String[].class);
                if (read == null) return fallback;
                List<String> out = new ArrayList<>();
                for (String entry : read) {
                    if (entry != null) out.add(entry.length() > maxLength ? entry.substring(0, maxLength) : entry);
                }
                return List.copyOf(out);
            } catch (RuntimeException e) {
                return fallback;
            }
        }

        @Override String display(List<String> v) { return String.join(", ", v); }
        @Override List<String> next(List<String> v, int direction) { return v; }
        @Override void cycle(ServerPlayer player, int direction) {}

        /** The whole list, comma separated, for a form's text field or a command replacing it outright. */
        @Override
        public List<String> parse(String typed) {
            List<String> out = new ArrayList<>();
            for (String entry : typed.split(",")) {
                String kept = entry.strip();
                if (kept.isEmpty()) continue;
                if (kept.length() > maxLength) return null;
                out.add(kept);
            }
            return List.copyOf(out);
        }

        /** {@code add <entry>}, {@code remove <entry>} and {@code clear} edit what is there; anything else replaces it. */
        @Override
        public @Nullable List<String> parseFor(ServerPlayer player, String typed) {
            String text = typed.strip();
            List<String> now = new ArrayList<>(get(player));
            if (text.equals("clear")) return List.of();
            if (text.startsWith("add ")) {
                String entry = text.substring(4).strip();
                if (entry.isEmpty() || entry.length() > maxLength) return null;
                now.add(entry);
                return List.copyOf(now);
            }
            if (text.startsWith("remove ")) {
                return now.remove(text.substring(7).strip()) ? List.copyOf(now) : null;
            }
            return parse(text);
        }

        @Override
        String accepts() {
            return "add <entry>, remove <entry>, clear, or the whole list separated by commas";
        }

        @Override
        @Nullable String offerTyped(ServerPlayer player, String typed) {
            return null;
        }

        @Override
        int rows(ServerPlayer player, List<ComponentDef> out, Layout at, int y) {
            int top = y;
            int wide = at.proseW();
            int line = 0;
            for (String text : Glyphs.wrap(label, wide)) {
                out.add(new ComponentBuilder("label:" + id() + ":" + line++, ComponentType.TEXT)
                    .bounds(0, y + 1, wide, LINE).prop(ComponentType.PROP_TEXT, text)
                    .prop(ComponentType.PROP_COLOR, LABEL_COLOR).build());
                y += LINE;
            }
            for (String text : hints(player, wide)) {
                out.add(new ComponentBuilder("hint:" + id() + ":" + line++, ComponentType.TEXT)
                    .bounds(0, y + 1, wide, LINE).prop(ComponentType.PROP_TEXT, text)
                    .prop(ComponentType.PROP_COLOR, HINT_COLOR).build());
                y += LINE;
            }
            String refused = refusalOf(player, id());
            if (refused != null) {
                for (String text : Glyphs.wrap(refused, wide)) {
                    out.add(new ComponentBuilder("err:" + id() + ":" + line++, ComponentType.TEXT)
                        .bounds(0, y + 1, wide, LINE).prop(ComponentType.PROP_TEXT, text)
                        .prop(ComponentType.PROP_COLOR, OPS_COLOR).build());
                    y += LINE;
                }
            }
            y += 3;
            int right = at.paneW - 10;
            int fieldW = right - REMOVE_W - 4 - INDENT;
            List<ComponentDef> controls = new ArrayList<>();
            List<String> entries = get(player);
            for (int i = 0; i < entries.size(); i++) {
                controls.add(new ComponentBuilder("le:" + generation(player) + ":" + id() + ":" + i, ComponentType.TEXT_INPUT)
                    .bounds(INDENT, y + 2, fieldW, 16)
                    .prop(ComponentType.PROP_VALUE, entries.get(i))
                    .prop(ComponentType.PROP_MAX_LENGTH, String.valueOf(maxLength)).build());
                controls.add(new ComponentBuilder("lr:" + id() + ":" + i, ComponentType.BUTTON)
                    .bounds(right - REMOVE_W, y, REMOVE_W, 20)
                    .prop(ComponentType.PROP_LABEL_KEY, "pandorical.settings.remove").build());
                y += ENTRY_ROW + 2;
            }
            int addFieldW = right - ADD_W - 4 - INDENT - RESET_W - 2;
            Map<String, String> mine = drafts.get(player.getUUID());
            String draft = mine == null ? "" : mine.getOrDefault(id(), "");
            controls.add(new ComponentBuilder("la:" + generation(player) + ":" + id(), ComponentType.TEXT_INPUT)
                .bounds(INDENT, y + 2, addFieldW, 16)
                .prop(ComponentType.PROP_VALUE, draft)
                .prop(ComponentType.PROP_PLACEHOLDER, "New entry")
                .prop(ComponentType.PROP_MAX_LENGTH, String.valueOf(maxLength)).build());
            controls.add(new ComponentBuilder("lp:" + id(), ComponentType.BUTTON)
                .bounds(right - ADD_W, y, ADD_W, 20)
                .prop(ComponentType.PROP_LABEL, "Add").build());
            out.addAll(enabled(player) ? controls : disabled(controls));
            out.add(resetButton(player, right - ADD_W - RESET_W - 2, y));
            y += ENTRY_ROW + 4;
            return y - top;
        }
    }
}
