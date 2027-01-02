# Pandorical Development

Pandorical is a bridge, not a content mod. Your mod runs entirely server-side and
*describes* what it wants: a screen, an overlay, a block, a keybind. Pandorical carries
that description to the client and renders it. Your mod ships no client code, no client
entrypoint, and no mixins.

The bet is the inverse of the usual one. You require players to have Pandorical
installed, and in exchange you get real UI instead of whatever can be disguised as a
vanilla container.

Everything below is also demonstrated running, in one place:
[pandorical-demo](https://github.com/fatlard1993/pandorical-demo) puts every component
type in a single screen and every world capability in a single frame. Clone it beside
this repo and `./gradlew runClient` if you would rather read a working screen than a
description of one.

## Adding it as a dependency

Pandorical is not published to a Maven repository. Either way, a mod compiles against a
checkout of Pandorical beside its own, and which way depends on whether the mod runs without it.

**A mod that needs Pandorical** includes it as a Gradle subproject and compiles against its
working tree, so an API change surfaces as a compile error at once:

```groovy
// settings.gradle
include ':pandorical'
project(':pandorical').projectDir = new File(rootProject.projectDir, '../pandorical')
```

```groovy
// build.gradle
dependencies {
    implementation(project(':pandorical'))
}
```

```json
// fabric.mod.json
"depends": {
    "pandorical": ">=15.0.0"
}
```

Set the floor to the first version with every API the mod calls. `"*"` loads against any
Pandorical and fails at the first call to something it does not have.

**The major version is the protocol, and the protocol is the gate.** Pandorical 15 serves every
client speaking protocol 15 or above and turns the rest away with a message naming the version to
install. A new word is a new channel, which an older client never registers and so never receives,
and a changed payload is a new channel beside the old one; neither refuses anybody, so neither
moves the major. It moves when a channel already in players' hands is dropped, which is the one
change that makes an existing client useless. So a floor of `>=15.0.0` says what it means: this mod
needs a Pandorical that still speaks 15.

The minor version carries new words, and the patch fixes. A mod calling an API added in 15.4 sets
`>=15.4.0`; one that only needs the basics can sit at `>=15.0.0` and keep working across the whole
15 line.

**A mod that only uses Pandorical when it is there** compiles against the built jar and applies
`gradle/dependent.gradle`, which finds the jar by the version Pandorical declares and refuses one
built from source other than what is in Pandorical's `src/` now (by content: the jar build records
a hash of `src/`, so a touched but unchanged file does not count):

```groovy
// build.gradle
apply from: file("../pandorical/gradle/dependent.gradle")
```

```json
// fabric.mod.json
"suggests": {
    "pandorical": "*"
}
```

Build Pandorical first (`./gradlew build -p ../pandorical`), and keep everything that touches its
types behind `FabricLoader.isModLoaded("pandorical")`.

Version targets live in `gradle.properties` (Minecraft, loader, Fabric API), and a mod's
`fabric.mod.json` takes them from there through `processResources` (`${minecraftDependency}`,
`${fabricApiVersion}`, `>=${loaderVersion}`) rather than writing them out; copy a current mod's
`build.gradle` for the derivation.

## Strings that fail silently

Three string shapes in this API look right and are not. Get any of them wrong and
nothing throws, nothing logs, and the feature is absent. That is why they come
before anything else.

**Capability strings are a fixed list**, the constants in `Capabilities`. A client declares
`Capabilities.CLIENT`, and nothing else is ever sent in the handshake:

`screens` · `content` · `camera` · `hud` · `structures` · `entity_overlays` ·
`chest_overlays` · `keybinds` · `hud_elements` · `skins` · `render_policy` ·
`animations` · `mount_policy` · `walkable_structures` · `dry_structures` ·
`scaled_structures` · `block_shapes` · `block_materials` · `structure_cells` · `declared_motion` · `block_cells`

Pass the constant, `hasCapability(player, Capabilities.SCREENS)`, and a typo is a compile
error. `hasCapability(player, "blockTints")` returns false forever, because `blockTints` is an
API surface, not a capability. Player inventory slots and buttons, block tints, block marks,
banner decals, pictures, map reliefs, action menus, keepsakes, entity models, swing styles, and built-in entity
renderers have no capability string and are not guarded that way; each is sent only to a client that registered
its channel, which Fabric answers with `ServerPlayNetworking.canSend`.

`Capabilities.Server.SETTINGS` and `Capabilities.Server.BLOCK_MARKS` are a server's announcements
about itself, for its clients to read. They are not client capabilities, so
`hasCapability(player, ...)` is false for them for every player, and says so in the log.

**Chest overlay ids keep their atlas prefix.** `minecraft:christmas` is not a sprite;
`minecraft:entity/chest/christmas` is. The wrong one draws magenta and logs nothing. See
[Chest overlays](#chest-overlays).

**Screen types and screen IDs are different keys.** Handlers register against the
*screen type* you passed to the `ScreenBuilder` constructor. Updates and closes address
a *screen ID*, which is generated per screen instance:

```java
screens.onAction("mymod:hello", "ok", handler);        // screen TYPE
screens.update(player, screenId, updates);             // screen ID
screens.close(player, screenId);                       // screen ID
```

A handler does not receive the ID. Get it from the player:

```java
String screenId = PandoricalApi.getOpenScreenId(player.getUUID());
if (screenId == null) return;
```

## Older clients

The whole point of this mod is that your mod ships without anybody reinstalling anything, so the
client in a player's hands is always older than the server it joins. What that client does with a
word it has never heard is therefore part of the contract, not an accident.

**A client below the gate is turned away, by name.** It leaves during configuration with "This
server needs Pandorical *version*", rather than dying on the first payload it cannot read.

**A client above the gate takes what it knows and skips the rest.** An unknown component type
draws nothing and its children draw as usual; set `ComponentType.PROP_FALLBACK` to name a type an
older client does have, and it draws that instead:

```java
new ComponentBuilder("dial", ComponentType.DIAL)
    .prop(ComponentType.PROP_FALLBACK, ComponentType.PANEL)
```

The same holds elsewhere: an unknown camera hint, perspective, animation target, chest overlay op,
tint type, tool kind or HUD element is skipped and logged once, never guessed at. A spec with more
fields than the client expects keeps the fields it knows.

**Ask the channel, not the version.** `ServerPlayNetworking.canSend(player, SomePayload.TYPE)` is
the only answer that cannot be wrong: a client registers a channel exactly when it has the code
that reads it. A capability string can be older than the feature it appears to cover, which is how
keybind rebinding once offered a button that did nothing.

**The server trims rather than kicks.** An encode failure disconnects the player it was aimed at,
so an overlong label or mark is shortened and logged once, naming the value. Check your own lengths
if the exact string matters.

**The client tells you what it could not do.** Your mod runs where you can see it and draws where
you cannot, so a word an older client lacks would otherwise be a feature that is absent,
with the only explanation sitting in a log on someone else's machine. Instead the client reports it
back, Pandorical writes it to the server log naming the player and the word, and you can listen:

```java
PandoricalApi.onNotUnderstood((player, kind, value) -> {
    if (NotUnderstood.COMPONENT_TYPE.equals(kind)) showThePlainScreenTo(player);
});
```

Each client reports each distinct word once per session, so it is a signal, not a stream. A client
older than reporting itself says nothing, so silence means "no news", never "understood".

**Growing a word without stranding anybody.** A new word is a new channel: a client that lacks it
never registers it, so `canSend` is false and nothing is sent. A changed word is a new channel
beside the old one, named `..._v2`, with the old one kept and the server picking the newest the
client can take. Nothing about either refuses a player, which is why neither moves the protocol.

## Guards and timing

```java
// Guards players without Pandorical, who are on Bedrock
if (!PandoricalApi.isAvailable(player)) return;

// Per-capability guard, for anything a client might lack
if (!PandoricalApi.hasCapability(player, Capabilities.HUD_ELEMENTS)) return;
```

`isAvailable(player)` and `hasCapability(...)` return false until the client's capability
handshake completes, which lands *after* the player's JOIN event, not before.
Do not push a screen or HUD straight from a JOIN handler: register it with
`PandoricalApi.onPlayerReady(player -> ...)`, which runs once the handshake is done. A fixed
delay of a few ticks is a guess that a slow handshake loses, and the push silently no-ops.

Content sync is tracked separately. Wait for it before opening anything that draws your
own blocks, items, or textures:

```java
if (PandoricalApi.isContentReady(player)) {
    screens.open(player, ...);
}
```

## Quick start

The whole path, from mod init to a screen a player can click:

```java
public class MyMod implements ModInitializer {
    private static final String SCREEN_TYPE = "mymod:hello";

    @Override
    public void onInitialize() {
        // Register handlers once, at init. They key on the screen TYPE.
        PandoricalApi.screens().onAction(SCREEN_TYPE, "ok", (player, data) -> {
            player.sendSystemMessage(Component.literal("Clicked."));

            String screenId = PandoricalApi.getOpenScreenId(player.getUUID());
            if (screenId != null) PandoricalApi.screens().close(player, screenId);
        });
    }

    public static void openHello(ServerPlayer player) {
        if (!PandoricalApi.isAvailable(player)) return;

        ScreenBuilder screen = new ScreenBuilder(SCREEN_TYPE)
            .size(176, 100)
            .title("Hello");

        screen.panel("bg", 0, 0, 176, 100, Map.of("border", "beveled"));
        screen.text("greeting", 8, 24, "Hello from the server.");
        screen.button("ok", 8, 60, 60, 20, Map.of("label", "OK"));

        PandoricalApi.screens().open(player, screen.build());
    }
}
```

Everything else in this document is a variation on that shape: build a description,
hand it to an API, register handlers for what comes back.

For the same thing at full size - every component type at once, with the code that
produced it - see [ShowcaseScreen.java](https://github.com/fatlard1993/pandorical-demo/blob/main/src/main/java/justfatlard/pandorical_demo/ShowcaseScreen.java)
in the demo.

## Component types

![Every component type on one screen](screenshot-components.png)

Screens and HUD overlays are composed from these component types:

`panel` · `scroll_panel` · `text` · `button` · `text_input` · `sprite` · `item_slot` ·
`item_icon` · `inventory_grid` · `map` · `radar` · `particle_burst` · `dial` · `pixel_canvas` ·
`player_face` · `keys` · `item_view` · `tile_map`

`ScreenBuilder` and `HudBuilder` carry shorthand for the ones used most. The rest,
`text_input` and `item_slot` among them, are built with `ComponentBuilder` and passed to
`component(...)`. There is no `.textInput(...)`; do not go looking for one.

## Screens

`ScreenBuilder` produces the `OpenScreenS2C` payload. It carries shorthand for the
common components, and `component(ComponentBuilder)` for anything needing nesting,
scale, or rotation.

```java
new ScreenBuilder(SCREEN_TYPE)
    .id("explicit-id")              // defaults to a fresh UUID per builder
    .size(280, 180)
    .title("Fletching Table")
    .pauseGame(false)
    .container(10, true);           // 10 server-backed slots + player inventory
```

Shorthand: `panel` · `scrollPanel` · `button` · `text` · `inventoryGrid` · `itemIcon` ·
`sprite`. Nested or animated components go through `ComponentBuilder`:

```java
screen.component(new ComponentBuilder("badge", "sprite")
    .bounds(10, 10, 16, 16)
    .scale(1.5f)
    .rotation(45f)
    .prop("texture", "mymod:textures/gui/badge.png")
    .child(new ComponentBuilder("label", "text").pos(2, 2).prop("text", "!")));
```

### Opening

```java
ScreenApi screens = PandoricalApi.screens();

screens.open(player, screen.build());

// Backed by a real server-side Container; slot 0 is read-only here
screens.openContainer(player, screen.build(), container, Set.of(0));
```

### Updating

Updates address components by ID inside an already-open screen. `ComponentUpdateBuilder`
builds them; the client interpolates geometry changes over the following ticks. A new position
is measured the way the component's own was when it was built, from its parent's corner or the
screen's, and a component that moves takes its children with it.

```java
String screenId = PandoricalApi.getOpenScreenId(player.getUUID());
if (screenId == null) return;

screens.update(player, screenId, List.of(
    new ComponentUpdateBuilder("greeting").prop("text", "Updated.").build(),
    new ComponentUpdateBuilder("badge").pos(20, 10).scale(2.0f).build()
));
```

Two props ride the same update path and are worth knowing by name. `visible`
(`ComponentType.PROP_VISIBLE`, any component) takes a component and its children out of
the screen entirely: not drawn, not clickable, not a navigator target. It is how a screen
swaps one set of controls for another in place - build both at open time, hide one, flip
them on a press - without reopening and losing whatever the player was carrying. A
`text_input` being revealed usually wants `focused` (`PROP_FOCUSED`) sent with it, so the
first keystroke lands without a click, and `submits` (`PROP_SUBMITS`) naming the screen's send
button, so Enter in the field presses it. `dim_slots` (`PROP_DIM_SLOTS`, `inventory_grid`)
names container slots to veil over their items, which is what a search result looks like:
the server names the slots that did not match and the rest of the grid is what is left lit.

```java
screens.update(player, screenId, List.of(
    new ComponentUpdateBuilder("sort").prop(ComponentType.PROP_VISIBLE, "false").build(),
    new ComponentUpdateBuilder("search_box")
        .prop(ComponentType.PROP_VISIBLE, "true")
        .prop(ComponentType.PROP_FOCUSED, "true").build(),
    new ComponentUpdateBuilder("chest").prop(ComponentType.PROP_DIM_SLOTS, "0,1,5").build()
));
```

A window resize rebuilds the screen from its definitions with every update since the open
replayed over them, so a swapped-in control stays swapped in. What a component keeps that
no prop holds - the text typed into a field, strokes painted ahead of the server - is carried
over to the rebuilt component.

### Declaring motion

Something that moves at a known pace is sent once, where it is heading and how fast, and the
client moves it; an update every tick is what this replaces. Only a client with
`Capabilities.DECLARED_MOTION` does this, so keep sending steps to the rest.

**A rotation turning at a rate.** With `turn_rate` (`PROP_TURN_RATE`, degrees per tick) set, a new
`rotation` is turned toward from wherever the component is drawn, at that rate, and held there.
It goes the way the numbers go, not the short way round: 350 to 10 is 340 degrees back, 370 is 20
forward. Send the next target when the motion changes, such as a cylinder jamming.

```java
boolean declared = PandoricalApi.hasCapability(player, Capabilities.DECLARED_MOTION);
screens.update(player, screenId, List.of(new ComponentUpdateBuilder("cylinder")
    .rotation(declared ? degreesAtFullTurn : degreesNow)
    .prop(ComponentType.PROP_TURN_RATE, declared ? degreesPerTick : 0f).build()));
```

**Maps laid side by side.** `view` (`PROP_MAP_VIEW`) is the map pixel drawn at the frame's top left
corner, and `sheets` (`PROP_MAP_SHEETS`) the maps of the same scale to draw past this one's edges,
`mapId,x,z` each, in this map's pixels. Dots, markers and the compass target may then lie past the
edge too. Both need a client with `Capabilities.MAP_SHEETS`; to any other, keep them on the map.

**Map dots that glide.** `mob_keys` (`PROP_MAP_DOT_KEYS`) gives each entry of a map's `mobs`
(`PROP_MAP_DOTS`) a key, comma-separated in the same order. A dot whose key was there last time
glides from where it is drawn to its new place over `interp_ticks`, so dots sent every ten ticks
with `interp_ticks` 10 move smoothly. An empty key, or a new one, is drawn where it lands.

```java
hud.update(player, OVERLAY, List.of(new ComponentUpdateBuilder("map")
    .prop(ComponentType.PROP_MAP_DOTS, "12,-4,-52429,minecraft:zombie;30,8,-13369549,minecraft:cow")
    .prop(ComponentType.PROP_MAP_DOT_KEYS, zombie.getId() + "," + cow.getId())
    .prop(ComponentType.PROP_INTERP_TICKS, 10).build()));
```

An orbit is `particle_burst`, already declared: count, radius and speed, and the client turns it.

### Played with the keys

`keys` draws nothing. While it is on screen the client holds the movement and use keys for
the server: WASD or the arrows for up, down, left and right, and space, E or enter for use.
Each time the set held changes it reports `held`, the names comma-separated, and once more,
empty, as the screen closes. Keep the set and act on it from your own tick, so holding a
direction walks at the server's pace however slow the connection. The keys it holds do
nothing else on that screen, so E does not close it; Escape still does. Offer it only to a
client declaring `Capabilities.HELD_KEYS`.

```java
screen.component(new ComponentBuilder("keys", ComponentType.KEYS));
screens.onAction(SCREEN_TYPE, "keys", (player, data) ->
    held.put(player.getUUID(), Set.of(data.getOrDefault(ComponentType.KEYS_HELD, "").split(","))));
```

### Painting by hand

`pixel_canvas` is a grid of palette-coloured cells the player paints with the mouse: drag
to lay the current ink under a square brush, right-click to report the colour under the
pointer. The client paints the moment the hand moves and reports each stroke; the server
applies the same stroke to its own copy and acknowledges it. Both ends run one rule,
`PixelCanvas#apply`, over the same cells and the same supply of ink, so they agree without
the cells being sent back. Send `pixels` again only when your copy moved some way the client
could not have predicted: a stroke you refused, or a change from outside the canvas.

```java
screen.component(new ComponentBuilder("canvas", ComponentType.PIXEL_CANVAS)
    .bounds(8, 8, 192, 192)
    .prop(ComponentType.PROP_CANVAS_COLUMNS, "32")
    .prop(ComponentType.PROP_CANVAS_ROWS, "32")
    .prop(ComponentType.PROP_CANVAS_PALETTE, "#FFF7E9A3,#FF993333,#FF334CB2") // up to 256
    .prop(ComponentType.PROP_CANVAS_PIXELS, PixelCanvas.encode(cells))
    .prop(ComponentType.PROP_CANVAS_SUPPLY, PixelCanvas.encodeSupply(supply)) // omit for unlimited
    .prop(ComponentType.PROP_CANVAS_INK, "1")
    .prop(ComponentType.PROP_CANVAS_ACK, "0"));

screens.onAction(SCREEN_TYPE, "canvas", (player, data) -> {
    PixelCanvas.Stroke stroke = PixelCanvas.Stroke.fromAction(data);
    if (stroke == null) return; // a pick: data.get(PixelCanvas.ACTION_PICK)
    PixelCanvas.apply(cells, 32, 32, supply, stroke, changedIndex -> { /* redraw it */ });
    screens.update(player, screenId, List.of(new ComponentUpdateBuilder("canvas")
        .prop(ComponentType.PROP_CANVAS_ACK, String.valueOf(stroke.seq()))
        .prop(ComponentType.PROP_CANVAS_SUPPLY, PixelCanvas.encodeSupply(supply)).build()));
});
```

Cells are bytes, read unsigned, so a palette can have up to 256 colours; `PixelCanvas.encode` is their base64. The supply lists only the inks there is any of, as `index:amount` pairs.

A right-click's report also says which cell it was on, `PixelCanvas.ACTION_AT` as `x,y` from the top
left, for a grid whose cells are things to pick rather than colours: a step sequencer's notes. A
client from 15.46.0 or before sends the colour alone.

A stroke carries the ink and brush the client saw while making it, so a colour chosen a
moment before the server heard about it still paints in that colour. They came from the
client: `apply` holds the brush to `PixelCanvas.MAX_BRUSH` and gives an ink past the end of the
supply none, and whether the ink is one your palette offers is yours to check.

### A map to move about in

`tile_map` draws a large map out of square pictures, asking for each as it comes into view. It is
dragged, steered with the movement keys or a pad's stick, and zoomed with the wheel or the plus and
minus keys, and draws its own zoom buttons. New in 15.63, and only on a screen without a container:
offer it only where `screens.takesTiles(player)` is true.

```java
screen.component(new ComponentBuilder("map", ComponentType.TILE_MAP)
    .prop(ComponentType.PROP_TILE_MAP_FILL, "true")          // the whole window, resized with it
    .prop(ComponentType.PROP_TILE_MAP_OF, "overworld")
    .prop(ComponentType.PROP_TILE_MAP_X, player.getBlockX())
    .prop(ComponentType.PROP_TILE_MAP_Z, player.getBlockZ())
    .prop(ComponentType.PROP_TILE_MAP_LEVELS, 4)
    .prop(ComponentType.PROP_TILE_MAP_SELF, "true")
    .prop(ComponentType.PROP_TILE_MAP_MARKS + "homes", TileMapMarks.encode(homes)));

screens.onAction(SCREEN_TYPE, "map", (player, data) -> {
    for (String tile : data.getOrDefault(ComponentType.TILE_MAP_WANT, "").split(",")) {
        // level/x/y: at level 0 a pixel is a block, and each level up covers twice as many across
    }
});
screens.sendTile(player, screenId, "map", level, x, y, png);   // an empty array for nothing there
```

Read the pictures off the server thread, and check what is asked for as you would any action: the
client chooses the numbers. Answer everything, since what goes unanswered is asked for again after
ten seconds. A picture sent unasked replaces the one the client holds, which is how a map stays
current; one the client has let go is dropped. The client keeps about 64 beyond those in view, in
memory only, and none once the screen closes.

### Hushing everything else

A screen for listening asks for quiet. `hushOtherSounds()` silences every other sound while the
screen is open: the world, weather, mobs, music, records, other players' bands. Still heard are
the sounds played to this player alone with `PandoricalApi.playShapedTo` (see "Shaped sounds from
the server") and the interface's own clicks, so what the screen plays is heard over nothing.

```java
ScreenBuilder screen = new ScreenBuilder(SCREEN_TYPE).title("Mixing Desk").hushOtherSounds();
screens.open(player, screen.build());
PandoricalApi.playShapedTo(player, at, preview, 16);   // heard
PandoricalApi.playShaped(level, at, song, 48);         // hushed for this player, heard by the rest
```

Nothing is stopped: hushed sounds play on at no volume, a loop begun under the hush included, and
come back at the volume they would have had the moment the screen is not the one open any more,
whichever way it went (its own button, Escape, `screens.close`, another screen, leaving). The hush
is sent as its own message to a client that has it; an older one opens the screen unhushed. New
after 15.49.0.

### Handlers

All key on screen type, all registered once at init.

```java
screens.onAction(SCREEN_TYPE, "confirm-button", (player, data) -> { ... });

// Catch-all for generated IDs, e.g. "recipe_0", "recipe_1", ...
screens.onActionFallback(SCREEN_TYPE, (player, data) -> {
    String componentId = data.get(ScreenApi.FALLBACK_COMPONENT_ID_KEY);
});

screens.onClose(SCREEN_TYPE, player -> { ... });
screens.onSlotChange(SCREEN_TYPE, (player, slotIndex, stack) -> { ... });
screens.onContainerRemoved(SCREEN_TYPE, player -> { /* return items */ });
```

`onContainerRemoved` is where items get handed back. A container screen closed without
returning its contents strands them on the server.

`onClose` runs only when the client closes the screen. A player who disconnects with it open, a
screen the server closes or replaces, and a server that stops never reach it, so state a mod keeps
per open screen is also dropped on `ServerPlayConnectionEvents.DISCONNECT` and
`ServerLifecycleEvents.SERVER_STOPPED`; kept only in `onClose`, it leaks into the next world.

## HUD

Shown working in [ShowcaseHud.java](https://github.com/fatlard1993/pandorical-demo/blob/main/src/main/java/justfatlard/pandorical_demo/ShowcaseHud.java), including suppressing a vanilla element and animating one by update.

```java
HudApi hud = PandoricalApi.hud();

HudBuilder overlay = new HudBuilder("mymod:unread")
    .anchor("bottom_center")
    .offset(-40, 60);

overlay.text("count", 0, 0, "3 unread");

hud.show(player, overlay.build());
hud.update(player, "mymod:unread", updates);
hud.hide(player, "mymod:unread");
```

Anchors: `top_left`, `top_right`, `bottom_left`, `bottom_right` (offset is a margin from
that corner), `center` (offset is a nudge from true screen center, for prompts that need
to sit near the crosshair), `bottom_center` (offsetX positions the overlay's left edge
relative to horizontal center, for sitting with the hotbar rows), `top_center` (the overlay's
own width is centred; hidden while the player list is open, since that is where it drops). See
the javadoc on `HudBuilder#anchor` for the full contract.

`particleBurst` draws lightweight local particle effects; `map` renders a map component.

### Standing in for vanilla elements

```java
hud.hideVanillaElements(player, "mymod", List.of(VanillaHudElement.FOOD_BAR));
hud.restoreVanillaElements(player, "mymod");
```

Suppression is keyed by the requesting mod, so two mods hiding different elements do not
clobber each other, and an element stays hidden while any of them still wants it hidden.
Chat, the player list, the sleep overlay and the demo timer are deliberately not
suppressible, nor are the spectator menu and tooltip while the player is spectating.

Clients lacking the `hud_elements` capability keep drawing vanilla's version. An overlay
meant to *replace* a vanilla element needs a layout that still works alongside it, or
should not be pushed to those clients at all.

## Content

A synced block's light is the server's: each state's emission travels with the block and
the client stand-in is built with it, so a torch on a slab glows on every client that has
Pandorical. Nothing to declare; the block's own `lightLevel` is what gets sent.

Its outline and collision shapes ride the same way, read from the real block state by state, so
the stand-in is aimed at and stood on where the server says. They travel as a table: each distinct
shape once, and per state an index into it, and a block whose table matches an earlier block's (a
set of dyed copies, say) names that one rather than sending it again. A state costs a byte or two
however many there are; what costs is distinct shapes. A client older than the packed layout
(`sync_content_config_v2`) is sent every state's boxes in full, as before.

A client that reaches play without the configuration-phase sync (it never registered that
channel) is sent the same content in play: packed too, and cut into chunks that each stay well
under the 1 MiB payload limit (`sync_content_v2`), so no amount of content leaves it with none.
Only a client older than that channel still gets the single per-state `sync_content` payload,
which past the limit reaches it as nothing. The server logs both sizes once at startup
("Content sync: ...").

A synced block sounds of itself too. The client builds a block it lacks from the settings of the
`baseBlock` named at registration, its sound set among them, and plays its own player's steps, hits,
breaks, falls and placements from that stand-in, while everyone else hears the real block from the
server. So the server sends each block's real sound sets wherever they differ from its base's, state
by state (a block whose sound follows its state, as a mixed slab's follows its top half, keeps doing
so), on a configuration channel of its own, `block_sounds`, and the stand-in plays those. Pick a
base for its shape and behaviour (a rail, a door, a slab); its sound no longer matters. Nothing to
declare. A client older than the channel keeps its base's sounds. To check your blocks in a
gametest, compare each state's `getSounds()` with `PandoricalApi.contentRegistry().standInSounds(id)`,
what a Pandorical client that lacks the block plays, state by state. New after 15.46.0.

Daylight goes the same way. A client that lacks a block judges by its outline whether the sky comes
down through it, and takes a level off the light inside a whole one. A block whose outline is whole
and whose `propagatesSkylightDown` is true all the same (glass, a block that is really what was
built in it) is named to the client on `block_sky`, and its stand-in lets the light in. Nothing to
declare: override the method on your block. A client older than the channel goes by the outline.

Register during `onInitialize`. Content syncs to clients in the configuration phase,
before Fabric's registry sync.

`content.solidRails()` makes every rail hold a player up: two pixels of deck on a flat one,
a ramp of steps on a slope, for players only, so carts and mobs are untouched. It rides the
content sync as a flag, and the same shape (`RailCollision`) is applied on both sides through
one mixin on `BaseRailBlock` plus the client's stand-in blocks, because a floor the client
cannot predict is one it keeps dropping the player through.

```java
ContentApi content = PandoricalApi.content();

content.registerBlock("mymod:my-block", new BlockRegistration(...));
content.registerItem("mymod:my-item", new ItemRegistration(...));
content.registerAsset("mymod/models/block/my-block.json", jsonBytes);
content.registerModAssets("mymod");   // auto-scans classpath assets/

// Repaint a vanilla item for Pandorical clients only
content.overrideVanillaItem("minecraft:rabbit_hide", new VanillaItemOverride(...));
```

`registerModAssets` is the usual call. Anything your mod draws (textures for entity
overlays, chest overlays, custom blocks) must be registered here or the client has
nothing to load.

### An item icon drawn as one stack

`item_icon` takes an item id, which draws the plain item. To draw one particular stack, with
what makes it look like itself (a build in its custom data, a glint, a dyed colour), also set
`item_components` to `ItemIcons.components(stack, registries)`: the stack's own components,
packed. A client older than 15.35 ignores it and draws the plain item, and so does one that
cannot read it. Components too large for one prop (32767 characters, packed) come back empty
rather than failing to send. Send only what the player may see: a shulker box's contents ride
along if you pack its stack. New in 15.35.

### An item to look at from every side

`item_view` takes the same `item_id` and `item_components` as `item_icon` and draws the item in the
round, as large as its bounds hold and sharp at any size: a build, a prize, whatever is worth more
than sixteen pixels. It turns slowly on its own; a player drags to turn it by hand, and it stays as
they left it. `turns` set to `false` starts it still. New in 15.61; name `item_icon` as its
`fallback`, which draws the same stack small on an older client.

```java
new ComponentBuilder("preview", ComponentType.ITEM_VIEW).bounds(x, y, 110, 110)
    .prop(ComponentType.PROP_ITEM_ID, "mymod:thing")
    .prop(ComponentType.PROP_ITEM_COMPONENTS, ItemIcons.components(stack, registries))
    .prop(ComponentType.PROP_FALLBACK, ComponentType.ITEM_ICON)
```

### Item models only Pandorical can draw

Ship the plain item model at `assets/<yourmod>/items/<name>.json`, as usual, and the one that
needs Pandorical at `assets/<yourmod>/pandorical/items/<name>.json`. A Pandorical client loads
the second in place of the first; an older one, or one without Pandorical, never looks there and
keeps the plain model, instead of failing to load a model type it has never heard of. This holds
in singleplayer too, where your mod's own jar supplies the assets. New in 15.30.

The model type Pandorical adds is `pandorical:cells`: an item drawn as a build its custom data
holds, a cube cut `n` to a side, scaled into one block. `data` names the custom data key, and
under it go `n` (1 to 16), an optional `height` (default `n`, for a build shorter than it is
wide), `palette`, a list of block states, and `cells`, a byte array of `n * height * n` indices
into the palette from 1, 0 for air, x fastest, then z, then y. Cells hidden behind solid
neighbours are left out, and each stack's data is read once, not every frame. Fluids draw
nothing, as in a block model. A stack without the data draws nothing, so give it a fallback:

```json
{
  "model": {
    "type": "minecraft:condition",
    "property": "minecraft:has_component",
    "component": "minecraft:custom_data",
    "on_true": {
      "type": "minecraft:special",
      "base": "mymod:item/model_block",
      "model": { "type": "pandorical:cells", "data": "build" }
    },
    "on_false": { "type": "minecraft:model", "model": "mymod:item/model" }
  }
}
```

`base` is the model the item's display transforms and particle come from: one whose parent is
`minecraft:block/block` shows the build at the angle a block item takes.

`pandorical:picture` draws a picture its custom data holds flat over a sprite, as a map's colours
lie on a map: `data` names the key, and `from` and `to` (default `[0, 0]` and `[16, 16]`) the
corners it covers, in the sprite's own pixels from the top left. Under the key go `columns` and
`rows` (1 to 64), `palette`, ARGB colours as an int array, and `cells`, a byte array of
`columns * rows` indices into the palette from 0, row-major from the top left, as a `Picture`
holds them. It draws unshaded, a hair in front of an `item/generated` sprite's face. A stack
without the data draws nothing, so lay it over the plain model:

```json
{
  "model": {
    "type": "minecraft:composite",
    "models": [
      { "type": "minecraft:model", "model": "mymod:item/print" },
      {
        "type": "minecraft:special",
        "base": "mymod:item/print",
        "model": { "type": "pandorical:picture", "data": "picture", "from": [2, 2], "to": [14, 14] }
      }
    ]
  }
}
```

**A model using it goes under `assets/<yourmod>/pandorical/items_v2/`**, not `pandorical/items/`:
a client from 15.30 to 15.35.0 reads the older folder but has never heard of the type, and would
draw the item as a missing model. A client from 15.35.1 prefers `items_v2` where both are shipped,
so a mod can give the older folder a model those clients can draw. New in 15.35.1.

### Entities

A new mob is a real entity type with its own class, goals, attributes, spawns and loot, which
Pandorical clients draw as a vanilla mob it is built on: the **base**. The client runs the base's
class under your type's id, at the base's size, with the base's renderer, dressed in your skin
or model. New in 15.20.

```java
public static final EntityType<Shark> SHARK = FabricEntityType.Builder.createMob(Shark::new,
        MobCategory.WATER_CREATURE, mob -> mob.defaultAttributes(Shark::createAttributes))
    .sized(EntityTypes.DOLPHIN.getWidth(), EntityTypes.DOLPHIN.getHeight())
    .build(ResourceKey.create(Registries.ENTITY_TYPE, id));

Registry.register(BuiltInRegistries.ENTITY_TYPE, id, SHARK);
PandoricalApi.content().registerEntity(SHARK, new EntityRegistration()
    .base(EntityTypes.DOLPHIN)
    .texture(Identifier.fromNamespaceAndPath("mymod", "textures/entity/shark.png"))
    .babyTexture(Identifier.fromNamespaceAndPath("mymod", "textures/entity/shark_baby.png"))
    .vanillaFallback());
```

- **The class extends the base's and adds no synced data.** The client decodes your entity's
  data by the base's layout, so a new `EntityDataAccessor` garbles it. Fields, attributes, goals
  and save data are all free. The first one of each type to load is checked, and a break is
  logged at error level.
- **Size is the base's.** The client sizes the stand-in from the base's dimensions, so register
  yours at the base's and put any extra bulk on the `SCALE` attribute, which every client reads.
- **Skins follow the base's model layout**, and most babies are drawn with a model of their own
  that lays its texture out differently: give `babyTexture` one laid out for that. `model` takes
  an entity model as `EntityModelApi` reads it, for the whole type; one set on a single entity
  through `EntityModelApi` wins.
- **Vanilla clients** are never paired with the entity unless `vanillaFallback()` is set, in which
  case they are sent the base. They read its name from your translation key; override
  `getTypeName` with `Component.translatableWithFallback` if they should read a word instead.
- **A client that has your mod installed too** (singleplayer, or a player who installed it) runs
  your real class; Pandorical still gives the type the base's renderer and dresses it.

## Camera

```java
CameraApi camera = PandoricalApi.camera();

camera.setDistance(player, 6.0f);
camera.setPerspective(player, "third_person_back");
camera.reset(player);
```

## Entity overlays

An extra texture layer on one specific living entity, for per-entity cosmetics. The
texture must follow that entity model's own texture layout; transparent pixels are not
drawn.

```java
PandoricalApi.entityOverlays().set(entity,
    Identifier.fromNamespaceAndPath("mymod", "textures/entity/my_overlay.png"));

PandoricalApi.entityOverlays().clear(entity);
```

Broadcast to every current and future tracker of the entity, so there is no player
argument. State is in-memory only and dropped when the entity unloads: re-call `set`
when your entity loads, from a tick hook reading your own persisted flag.

## Head rings

A ring round the top of one creature's head, a flower crown or a circlet, fitted to the head its model
has: any mob's, any mod's, grown or young, from one 64 by 8 picture. It is a layer of its own, over
wool, armour and an entity overlay. It lies level round the top however the
head slopes. A model with no part named `head` wears it round its biggest box.

```java
PandoricalApi.headRings().set(cow, Identifier.fromNamespaceAndPath("mymod", "textures/entity/circlet.png"));
PandoricalApi.headRings().clear(cow);
```

The picture's top three rows lie on the head, outer edge first; the next three hang down its sides,
rim first. Each side starts eight pixels along from the last, so draw something that repeats every
sixteen. In memory only, like an overlay: set it again when the entity loads. Sent only to clients
that registered `pandorical:entity_head_ring`.

## Display spins

A display entity can turn by itself on the client: say once how fast, instead of sending a new
transformation every tick. It is drawn as its own transformation and then turned about a pivot
round an axis, both in the display's frame after that transformation, where a block display's
block spans 0 to 1 and an item display's item is centred on 0. The transformation can still glide
between poses as usual and the turn rides on it, so a wheel goes on turning on a car that drives,
and only the car's poses are sent.

```java
DisplaySpinApi spins = PandoricalApi.displaySpins();

// A quarter of a turn every tick, round its own middle, for 24 ticks: six turns, ending as it began.
spins.spin(display, new Vector3f(0.5f), new Vector3f(1, 0, 0), 90f, 24);
spins.spin(display, pivot, axis, degreesPerTick, 0);  // until stopped
spins.stop(display);
```

After its ticks it holds the angle reached, so a whole number of turns ends looking as it started.
It reaches the players tracking the display, and anyone who comes into view later sees it as far
round as it has got. In memory only, dropped when the display unloads.

A client that cannot take it, `spins.canSpin(player)` false, draws the transformation alone. If
those players need to see it turn, key the transformation as before. Vanilla's own glide is no
substitute: it takes the short way round, so one glide can never pass half a turn, and it moves the
translation in a straight line, so anything turning about a point off the display's origin cuts the
corner between poses.

A block display on a Pandorical client is coloured as its block would be standing where the
display stands (its block position), not in the plain colour the game gives a block that stands
nowhere: oak leaves, grass and water take the biome's colour there, so a felled tree's falling
leaves keep the colour they had standing. Fixed colours (birch, spruce) and untinted blocks are
unchanged. The colour follows the display's own position, not where its transformation carries it.

It is shaded as a placed block is, too, rather than lit like a block held in the hand: each face by
the way it points in the world once the display's transformation and any spin have turned it (up
full, north and south 0.8, east and west 0.6, down 0.5, the nether's flatter shades in the nether),
blended between those for a face turned part way, so a falling trunk keeps the shade it had standing
and lands without a jump. A face its model shades as a fixed direction (a plant's cross, a vine, a
ladder) keeps that shade however it turns, as placed. Its light is still the display's own, one
value for the whole block, and there is no ambient occlusion.

## Swing styles

A held tool can swing heavy: the arm drawn back and held, then snapped through the blow, then
eased back to rest, in first person and third, on the player swinging and on everyone watching.
New in 15.49.

```java
// Every stack carrying the enchantment swings heavy.
PandoricalApi.swings().style(MyEnchantments.POWERSTRIKE, SwingStyle.HEAVY);
// Or every item in a tag, in a style of your own.
PandoricalApi.swings().style(MyTags.HAMMERS, new SwingStyle(0.25F, 0.15F, 0.3F, 90F));
```

Declare them at mod init: they are the server's, not a world's, and each player is told them all
on arrival; one declared later reaches the players already there. The first rule covering a stack
wins, in the order declared. Players and mobs alike swing in the style of what they hold.

**Only the drawing changes.** How long a swing lasts, mining speed and attack timing are the
game's: the style redraws the swing the game is already playing. So the curve is over the swing's
own length, the item's `minecraft:attack_animation` duration (6 ticks unless the item says
otherwise). A heavy swing reads best at 8 to 12; give the item that duration too, which is also
what a player without Pandorical sees, a slower swing of the ordinary kind.

**The curve**, `SwingStyle(windUp, snap, landing, cockBack)`, each share of the swing's length:

- **wind-up**, the first `windUp`: the game's swing has not begun, and the arm is drawn back
  `cockBack` degrees, fast at first and hanging at the top. Third person, that is the arm lifted from
  its pose (over the shoulder at 110); first person, the hand raised and drawn in toward the middle,
  tipped back by 0.3 of it, so the whole head of a pickaxe, axe or shovel stays in view.
- **snap**, the next `snap`: the draw-back lets go as the game's swing runs, both accelerating,
  to `landing` of the way through the game's own motion. The game's swing is at its furthest a
  quarter of the way through, so a landing just past 0.25 lands the blow as the snap ends.
- **settle**, the rest: the game's swing eases out from there to rest.

`SwingStyle.HEAVY` is `(0.30, 0.15, 0.30, 110)`: on a 10-tick swing, a 3-tick draw-back, a snap of a
tick and a half, a long settle. Holding the button to mine starts the next swing half way through
the last, so a style for a mining tool keeps `windUp + snap` at or under 0.5, or the blow is never
seen while mining.

**A held swing is a steady chop.** A swing that starts while the last is still under way, every
restart while the button is held, is drawn as `style.held()`: 0.3 of the wind-up and of the
draw-back, the snap in 0.7 of the time, landing in the same place (for `HEAVY`, 33 degrees over 0.09
of the swing, snapping in 0.105). A swing from rest gets the whole wind-up. Each entity's swing
keeps which it is, the player's own and everyone else's alike. Values out of range are refused at the call (`IllegalArgumentException`).

Only the whack, the swing of a sword, axe or pick, is styled; a spear's stab is the game's.
`swings().canSee(player)` says whether a client draws them; sent only to clients that registered
`pandorical:swing_styles`. A client that does not know a kind of rule reports
`NotUnderstood.SWING_RULE` and draws those stacks' swings as the game does.

## Entity models

A living entity drawn with a model your mod ships: its own parts moved and resized, or new
geometry in place of its own, or both, with a texture if you like. New in 15.16.

The model is content, shipped like a block model: a JSON file at
`assets/<yourmod>/pandorical/entity_models/<name>.json`, sent by `registerModAssets` (or
`registerAsset`), and named by the id `<yourmod>:<name>`.

```json
{
  "texture": "mymod:textures/entity/lantern_bearer.png",
  "transforms": {
    "head":     { "scale": 1.25, "offset": [0, -1, 0] },
    "left_arm": { "scale": [1, 1.5, 1] }
  }
}
```

```java
// A zombie that carries the lantern drawn as a lantern bearer, at its own size.
PandoricalApi.entityModels().set(zombie, Identifier.fromNamespaceAndPath("mymod", "lantern_bearer"));
// Or with a texture chosen per entity, drawn at 1.5 times the size its scale attribute gives it.
PandoricalApi.entityModels().set(zombie, model, texture, 1.5F);
PandoricalApi.entityModels().clear(zombie);
```

**Transforms** act on the entity's own model, by part name, after its animation has posed it, on
every model drawn for the entity: its body, its armour, a stray's coat. Each is `scale` (one number
or three) then `offset`, in model pixels - `pose.scaled(scale).translated(offset)`, the two steps
the game's own mesh transformers are built from. Position is scaled with the part, so a scale about
a part's pivot needs no offset; an offset moves the pivot. They keep everything the entity does:
walking, aiming, swinging, held items (kept at their own size on a resized arm), worn heads, armour.
Prefer them when the entity's own texture will do. Only top-level parts are named; a child moves with
its parent. Names a model does not have are skipped.

**Geometry**, under `parts` with a `texture_size`, replaces the model: a tree of named parts, each
with `pivot`, `rotation` (degrees), `scale`, `children`, and `cubes` of `origin`, `size`, `uv`,
`inflate` and `mirror`, in the game's units - sixteen to a block, y down, the feet at 24. It is
built into a fresh instance of the model class the entity's renderer already uses, so the game's
animation for that class drives it. That is where it stops: the class must take only its root part,
and the geometry must have every part the class finds by name - for a humanoid mob `head` (with a
child `hat`), `body`, `right_arm`, `left_arm`, `right_leg`, `left_leg`; for anything else, whatever
that class looks up. Geometry that does not fit is not drawn. Layers keep their own models: armour,
clothes and held items follow the named parts' poses, not the shape of your cubes.

**Added parts**, under `add`, hang more parts on an entity registered with its own body, for that one
entity: `"add": {"head": {"horn": {"pivot": [...], "cubes": [...]}}}`. They are written as `parts`
are, cut from the same texture, and move with the part they hang on; the body keeps its shape and its
animation. A part named as one already there takes its place, and a name the body has not got is skipped. New in 15.61.1: an older client, and an entity drawn
with the game's own model, is drawn without them and reports nothing.

**Size.** The hitbox is the server's, from the scale attribute, and is what a vanilla client, or a
Pandorical older than 15.16, draws. `drawScale` multiplies the drawn size only, on a client that has
this: a mod that halved the attribute for a small hitbox and ships a model already small passes 2.

A client that cannot find, read or fit a model draws the entity as it was and reports
`NotUnderstood.ENTITY_MODEL` with the id. Shaped like entity overlays: broadcast off tracking, kept by
UUID in memory, dropped on unload, so set it again when the entity loads; `get` says what the server
has set. Sent only to clients that registered `pandorical:entity_model`.

There is still no custom animation: a model moves as its entity's own model class moves it.

## Disguises

A living entity drawn as another kind of mob, for clients with Pandorical 15.46 or later:

```java
PandoricalApi.disguises().set(npc, EntityTypes.PILLAGER);
PandoricalApi.disguises().clear(npc);
```

The client draws the game's own mob in its place: a stand-in of that kind, never added to the level,
put where the entity is and posed as it is every frame. It walks, turns, looks and swings with the
entity, burns and flashes red with it, holds and wears what it holds and wears, and carries its name.
Only the drawing changes: the hitbox, sounds and behaviour stay the entity's, and a client without
this draws the entity as itself. A kind that is not living (a boat, an arrow) is drawn as the entity.
Set over an entity model, the disguise is what is drawn.

Kept, sent and dropped as entity models are: broadcast off tracking, kept by UUID, dropped on unload,
so set it again when the entity loads. Sent only to clients that registered `pandorical:entity_disguise`.

A player put behind a mob's eyes can be shown that very mob, coat, size and all, when they look on from
outside, for clients with Pandorical 15.64.1 or later:

```java
PandoricalApi.disguises().inhabit(player, mob);
PandoricalApi.disguises().inhabit(player, null);
```

Their game leaves the mob out in first person and their own figure out in third. From outside, the view of a
low mob swings about a point above it, and one pressed into the mob by a wall or the ground leaves the mob out. Say it before the mob is
sent to them. Where `canInhabit(player)` is false nothing is sent: keep the mob from that player instead.


## Bodies

A death drawn as a limp fall, and a figure drawn in place of a block, for clients with Pandorical
15.61 or later:

```java
Vec3 push = PandoricalApi.bodies().push(dying, source);
PandoricalApi.bodies().fall(dying, push, BodyApi.Landing.FADES);
```

Call `fall` as the entity dies (`ServerLivingEntityEvents.AFTER_DEATH` will do). Everybody tracking
it, and the player themselves, is sent one message, and their client does the rest: the entity's own
renderer draws it thrown over the world's blocks, its limbs hanging by the names the game gives a
model's parts (`arm`, `leg`, `wing`, `tail`, `head` and the like). The dying entity is not drawn
meanwhile. A client keeps at most 24 at once; the server keeps nothing.

A `Landing` says what the fall comes to. `FADES` lies a moment and goes in a puff. `on(pos)` also holds
back the drawing of a block the death put down, a grave say, until then. With a `figure`, the entity id
of something lying in the sleeping pose, the fall ends in that pose and place, and the figure is not
shown until it has.

`drawnInstead(viewer, entityId, pos)` stops that viewer's client drawing the block entity at `pos` for
as long as it has that entity. The block is still there to aim at and click. Tell each viewer again
whenever they are sent the entity again.

## NPCs

`PandoricalApi.npcs()` makes and finds non-player characters: somebody a mod can put in the world and count on finding there. An NPC is the game's mannequin made to walk, turn, talk and answer a click. It never despawns, takes no hurt but `/kill` and the void, cannot be shoved, and goes by a **handle** unique on the server, so a quest can send a player to one and know they will be there. Vanilla clients see a mannequin wearing its skin; Pandorical clients see its model or disguise too. [npcd](https://github.com/fatlard1993/npcd) is the in-game tool ops make and script them with; this is the code underneath.

```java
Npc guide = PandoricalApi.npcs().create(level, pos, 0F, "guide", null);
guide.setShownName(Component.literal("The Guide"));
guide.setSkin(new Skin.OfPlayer("Notch"));
guide.setModel(Identifier.parse("mymod:wizard"), null, 1F);

guide.then(Task.walk(door));
guide.then(Task.say(Component.literal("This way.")))
    .thenRun(() -> openTheDoor());

PandoricalApi.npcs().interact().register((npc, player) -> {
    if (!npc.getHandle().equals("guide")) return InteractionResult.PASS;
    npc.now(Task.lookAt(player));
    return InteractionResult.SUCCESS;
});
```

- **`now(task)`** drops what it was doing and does this. **`then(task)`** queues it. Both return a `CompletableFuture<Boolean>`: `true` when the task finished, `false` when it failed or was dropped (`task.wasDropped()` tells which).
- **`Task.call(npc -> ...)`** runs your own code at its place in the queue. Extend `Task` for something that takes time: `start`, `tick` until `DONE` or `FAILED`, and `stop` if it is dropped.
- **`runProgram(...)`** gives it a program, the language copper golems run (see Programs and workers). Queued tasks come first; the program waits behind them.
- **`interact()`** hears a right-click. Return anything but `PASS` to answer it; after every listener passes, the program's `on click` lines answer if one matches what the player holds. A listener whose answers belong after the program's asks `npc.answerWithProgram(player)` itself first, as npcd does.
- **`load()`** hears an NPC come into the world, made or loaded with its chunk. Its queue is empty then, so this is where a mod picks a script back up. **`removed()`** hears one leave for good.
- **`find(server, handle)`** gives a loaded NPC. **`where(server, handle)`** says where any NPC is or was last seen; **`all(server)`** lists them.
- **`NpcSkins.fromBytes(server, png, slim)`** keeps a skin image under the world for `npc.setSkin(...)`: a 64x64 PNG, its size read from the header before it is decoded. Where the bytes came from is the caller's; PvP Dimensions' demo guides wear their mod's this way.

| class | what it holds |
|---|---|
| `npc.Npc` | the entity: a `Mannequin` adding no synced data, so Pandorical clients run a plain mannequin in its place (`EntityRegistration.base(MANNEQUIN)`) and vanilla clients are sent one. Its look, owner and program are saved |
| `npc.Npcs` | the entity type `pandorical:npc`, the events, and keeping handles unique as NPCs load |
| `npc.Task`, `npc.Pathing` | steps of a script; A* over standable blocks, since a mannequin is not a `Mob` and the game's navigation is closed to it |
| `npc.NpcWorker` | the NPC as the program runner drives it, walking by `Pathing`, with its owner's rights; an NPC with no owner opens only what is open to everyone |
| `npc.NpcIndex` | every NPC by handle, loaded or not, on the overworld |
| `npc.Skin`, `npc.NpcSkins` | what it wears; image skins kept under the world by SHA-1 and handed to `SkinApi` once per server life. An image skin's profile carries a UUID made from its hash, and the image is sent before the profile is set, since a client looks a profile up once |

NPCs were npcd's until 15.48.0. Saved ones still load: `LegacyNpcTypeMixin` reads the type `npcd-justfatlard:npc` as `pandorical:npc`, `Npc` reads its old `npcd` part of the save, and holds the clicks and errands npcd kept there, raw, until npcd takes them (`takeLegacy`). The handle index and image skins are read from npcd's old places too.

## Screen files

A screen can be written as a JSON file rather than built in code: `data/<namespace>/pandorical/screens/<path>.json`,
in a datapack or a mod's own resources, named `<namespace>:<path>`. A golem's or an NPC's program opens one for
the player who clicked with `show <namespace>:<path>`, and each `choice` under it names a button by its id:

```json
{
  "title": "The Forge", "width": 200, "height": 90,
  "components": [
    { "id": "bg", "type": "panel", "x": 0, "y": 0, "w": 200, "h": 90, "props": { "border": "beveled" } },
    { "id": "hello", "type": "text", "x": 10, "y": 12, "props": { "text": "Welcome, {clicker}. {worker} can mend that." } },
    { "id": "mend", "type": "button", "x": 10, "y": 60, "w": 85, "h": 20, "props": { "label": "Mend it" } },
    { "id": "leave", "type": "button", "x": 105, "y": 60, "w": 85, "h": 20, "props": { "label": "Not now" } }
  ]
}
```

Each component has an `id` (unique in the file), a `type`, `x`, `y`, `w`, `h`, `props` as
`ComponentBuilder.prop` takes them, and `children` for a panel's. Every type in the list above but the
container-backed ones (`item_slot`, `inventory_grid`) can go in a screen file. `{clicker}` in any prop or the
title becomes the player's name, and `{worker}` the golem's or NPC's. Pressing a button closes the screen and
reports its id; closing it, walking away, or another screen opening reports none. A file with something wrong
is skipped and the reason logged; files are read again on `/reload`.

From Java, `PandoricalApi.screenFiles()` lists them and shows one, with words of the caller's own to fill in:

```java
PandoricalApi.screenFiles().show(player, Identifier.parse("mymod:forge"), Map.of("worker", "Smith"),
    (who, button) -> { if ("mend".equals(button)) mend(who); });
```

Nothing new is sent to clients: a screen file goes out as any built screen does, so any client with
Pandorical draws it.

## Trades

Pandorical has no trade screen; a mod that has one provides it, and whatever hands players things
uses it where it can:

```java
PandoricalApi.trades().provide(provider);   // the mod with the screen, once, at start
if (PandoricalApi.trades().available(player)) {
    PandoricalApi.trades().offer(player, Component.literal("Guide"), kit, accepted -> { ... });
    PandoricalApi.trades().trade(player, from, gives, Component.literal("2 Emerald"),
        put -> paid(put) >= 2, paid -> { ... });   // null when called off
    PandoricalApi.trades().show(player, from, kit, accepted -> { if (accepted) equip(player); });
}
```

What is offered is the caller's, taken out of its hands first: accepted or traded, the provider puts it
in the player's inventory; refused, closed, walked off or `close(player)`, the provider has moved none
of it and the caller puts it back. `show` is an offer whose items the provider never moves: accepted,
the caller hands them over its own way, a kit worn as well as carried. A trade's `enough` is asked of what the player has put in each time
it changes, and the other side accepts exactly while it holds; finished, `done` gets everything the
player put in. Each callback comes once, on the server thread. [Player Trade](https://github.com/fatlard1993/player-trade) provides one.

## Curios for the wandering trader

Every wandering trader brings one offer besides his usual stock, drawn from the tag
`#pandorical:wandering_trader/curio`: something odd or fun from one of the mods installed. A mod adds
one with two data files and no code. The trade, a vanilla one, under any name of your own:

```json
// data/a-mod/villager_trade/curio.json
{
  "wants": { "id": "minecraft:emerald", "count": 3 },
  "gives": { "id": "a-mod:whirligig" },
  "max_uses": 1
}
```

and its place in the tag, which adds to the other mods' entries rather than replacing them:

```json
// data/pandorical/tags/villager_trade/wandering_trader/curio.json
{
  "values": [ "a-mod:curio" ]
}
```

One curio is picked, each entry as likely as any other, and it is first in his list. With no entries
from anybody he is exactly as vanilla. A trader keeps what he came with, so a change to the tag shows
on the next one to arrive.

- **What belongs there** is a curiosity somebody buys on a whim: cheap, one or two uses, and never a
  better deal than making the thing in bulk. Give one entry per mod, or yours crowd out the rest.
- **An item made as the trade is** comes from `given_item_modifier`, one item modifier or a list of them:
  `minecraft:set_item` with a `"condition"` of `minecraft:random_chance` picks among several, and a
  loot function a mod registers builds whatever it likes. One that comes out empty, or a
  `merchant_predicate` that fails, passes the turn to another curio. Item modifiers take `"type"` and
  `"condition"`; the older `"function"` and `"conditions"` are ignored without a word.
- **An entry that may not exist** (a trade with load conditions, or another mod's) is written
  `{ "id": "a-mod:curio", "required": false }`. A plain id nothing answers to makes the game drop the
  whole tag, everybody's curios with it.
- **An op** takes a curio out, or chooses the whole list, with a data pack whose copy of the tag says
  `"replace": true`.
- A trader whose stock another mod replaces, as Villager Tradeships does aboard its ships, has none.

A test calls `Curios.offers(level, pos, "a-mod:curio", times)`, from the test kit: the offers the trade
makes, each made afresh, once it has checked the trade is in the tag.

It needs Pandorical 15.56.0. On an older one the files do nothing.

## Finds in the game's gift tables

A sniffer's dig, a cat's morning gift, a villager's gift to a hero and a piglin's barter are loot tables,
and a loot table has no tag for mods to share: a file at the game's own path replaces it. Add to one from
code, with a pool of its own that points at a table of your mod's, so the odds stay data:

```java
LootTableEvents.MODIFY.register((key, table, source, registries) -> {
    if (!source.isBuiltin() || key != BuiltInLootTables.SNIFFER_DIGGING) return;
    ResourceKey<LootTable> ours = ResourceKey.create(Registries.LOOT_TABLE, Identifier.parse("a-mod:gameplay/sniffer_digging"));
    table.withPool(LootPool.lootPool().add(
        NestedLootTable.lootTableReference(registries.lookupOrThrow(Registries.LOOT_TABLE).getOrThrow(ours))));
});
```

```json
// data/a-mod/loot_table/gameplay/sniffer_digging.json
{
  "type": "minecraft:gift",
  "pools": [{
    "rolls": 1,
    "condition": { "type": "minecraft:random_chance", "chance": 0.01 },
    "entries": [{ "type": "minecraft:item", "name": "a-mod:whirligig" }]
  }]
}
```

- **A pool of its own** comes besides the game's gift, so its chance is the one written, whatever other
  mods add, and theirs is untouched. An entry in the game's pool would take from everybody's.
- **The table named must exist.** A reference to one that does not fails every loot table's loading.
- **`isBuiltin`** leaves a table a data pack has rewritten as its author wrote it. An op changes the odds
  with a data pack's copy of your mod's table.
- **A barter** (`"type": "minecraft:barter"`) says only who gives it, not where. With a function that needs
  `minecraft:origin` in it, as `minecraft:exploration_map` does, the game loads no world at all.

How often each happens: one sniffer digs at most every 8 minutes; one cat brings a gift on 7 mornings in
10 its owner sleeps till; a villager throws a hero a gift every half minute to five and a half; a piglin
barters as fast as it is fed.

A test calls `LootFinds.wrong(level, pos, table, chances, times)`, from the test kit: the table rolled as
the game rolls it beside the game's own copy, each vanilla gift as often as ever and each find at its chance.

## Pictures

A grid of palette-coloured cells standing in the world as a thin panel, at any yaw, tilt and
size, anchored to an entity: a canvas on an easel, a board anything can be painted onto and seen
changing. Like entity overlays, a picture is broadcast off the anchor's tracking, so there is no
player argument and nobody out of range is sent anything.

```java
PandoricalApi.pictures().show(anchor, new Picture(columns, rows, paletteArgb, cells,
    new Picture.Pose(dx, dy, dz, yaw, tilt, widthBlocks, heightBlocks),
    backArgb, thicknessBlocks));
PandoricalApi.pictures().paint(anchor, changedIndices, newValues); // just what changed
PandoricalApi.pictures().clear(anchor);
```

The pose places the middle of the picture's bottom edge, offset from the anchor; yaw turns it the
way an entity's yaw does. The front is drawn unshaded, as vanilla draws a map in a frame, so a
colour looks the same whichever way the picture faces; the back and edges take `backArgb`, or are
left out when its alpha is nought. An invisible item display makes a good anchor: persistent,
tracked, and nothing to hit. State is in memory and dropped when the anchor unloads, so show it
again when your anchor loads. mc-paint's easel is the working example.

## Captures

A picture of what a player sees, taken by their own client: the world as their screen shows it,
cropped square from the middle of the window and scaled to the side asked for, with the HUD, hand
and crosshair left out the way F1 leaves them out. New in 15.15.

```java
if (!PandoricalApi.capture().canCapture(player)) return;   // a client older than 15.15
PandoricalApi.capture().request(player, 512).thenAccept(capture -> {
    if (capture.isEmpty()) return;                          // declined, left, or too slow
    int[] argb = capture.get().argb();                      // 512 * 512, row-major
    byte[] png = capture.get().png();                       // the file as the client sent it
});
```

The future completes on the server thread. It is empty when the client had a screen open over the
world, left, sent anything but a PNG of exactly that side, or did not answer within ten seconds;
asking again for a player whose last capture has not completed is answered empty at once. The
picture comes in 32 KB slices, because vanilla refuses a serverbound payload larger than that, so
a large side takes a moment.

The pixels are the player's own upload: a modified client can send any picture of the right
size. Use a capture for what the player chose to show, never as evidence of the world.
redstone-photography's camera is the working example.

From 15.22 a client can also draw the world from somewhere else: a viewpoint the server names,
looking along an entity's yaw and pitch, at a 70 degree field of view.

```java
if (!PandoricalApi.capture().canCaptureFrom(player)) return;   // a client older than 15.22
PandoricalApi.capture().request(player, 512, eye, yRot, xRot).thenAccept(capture -> { ... });
```

The client draws it between frames into the main target, as vanilla draws a panorama, so the next
frame covers it before the screen shows it and an open screen does not stop it. The view is
detached, so the player's own body is in the picture when it stands in view, and their hand and
screen overlays are not. Which sections can be seen is worked out from the viewpoint and waited
for, then the player's own answer is put back. A section the player has never had in view may not
be built yet; the client tries again each tick until it is, for at most a second, and then sends
what it has. It can only draw what it has loaded, so ask a player who has the viewpoint's chunk:
`chunkMap.getPlayers(chunk, false)`. It shares the one-capture-at-a-time limit with `request(player, side)`.
redstone-photography's placed camera is the working example.

## Portals

Nether portals are vanilla's until a mod or an op says otherwise, and `PandoricalApi.portals()` is
where a mod says it:

```java
PandoricalApi.portals().pairNetherPortals(true);    // each portal goes back the way it came
PandoricalApi.portals().immersivePortals(true);     // see through them, step through them
PandoricalApi.portals().keepOutOfPairing((level, pos) -> isMine(level, pos));
PandoricalApi.portals().lookThrough((viewer, level, pos) ->
    isMine(level, pos) ? PortalApi.FarEnd.of(whereMineLeads(level, pos)) : null);
```

Both switches are defaults: the last mod to call wins, and an op's choice on Pandorical's page
outranks them all. Immersive portals pair as well, unless an op has turned pairing off, because a
view needs a far side that stays put.

Immersive, a player waits half a second in a nether portal instead of four. A Pandorical client
also draws what is past it: twice a second the server sends each player the blocks either side of
the far end of the portal nearest them, a dozen deep, and the client draws them behind the sheet
with vanilla's swirl over the top. It is a short look, and the swirl is what hides that.

A portal kept out of pairing has no partner to show, so a mod that sends travellers somewhere
itself answers `lookThrough` with any block of the portal its own leads to. It is asked per player,
for portals that lead each traveller somewhere of their own, and null passes the question on.

`FarEnd.of(portal)` lays the view out the way vanilla carries a traveller: sheet middle to sheet
middle, turned a quarter between sheets facing different ways, so each side of the near sheet shows
the side of the far one a traveller walking in from there comes out of. A mod whose trips always
come out of one face says which, `FarEnd.outOf(portal, face)`, and both sides of the near sheet show
what stands in front of that face, turned so that walking in is walking out of it. A face the far
sheet does not have is taken as none. pvp-dimensions' arena exits, which put each player back on
the side of the gate they came in by, are the working example.

## Chest overlays

Draw particular chests with a different texture, so a player can tell (say) the ones a
village generated from their own.

```java
ChestOverlayApi chests = PandoricalApi.chestOverlays();

chests.replace(player, texture, positions);  // state the whole truth; the call for a join
chests.add(player, texture, positions);      // mark more, leave existing marks alone
chests.remove(player, positions);            // unmark, whatever texture they carried
```

Unlike entity overlays these are addressed to one player, because whether a chest
deserves marking can depend on who is looking.

The texture is a sprite **id** in the vanilla chests atlas, and it keeps the atlas's
directory prefix: `<yourmod>:entity/chest/<name>`, not the bare `<yourmod>:<name>`. A
bare name resolves to no sprite and the chest draws as missing-texture magenta, which is
the only symptom you get. No extension, and no `_left` / `_right` suffix: the client
appends those itself for each half of a double chest. Ship all three files
(`<name>.png`, `<name>_left.png`, `<name>_right.png`) under
`assets/<yourmod>/textures/entity/chest/`.

**A block that is no chest wears a look**, through the same three calls: an id outside `entity/`,
`<yourmod>:block/barrel/red`, is a folder of textures, and each texture of the block's own model is
swapped for the one of the same name there (`textures/block/barrel/red/barrel_side.png`), so facings,
open lids and break particles follow without a model of your own. Name the block by shipping
`assets/<its namespace>/pandorical/repainted/<block>.json` holding `{}`. Looks and chest marks are kept
apart. Blocks aboard a structure or in a miniature are drawn without one. New in 15.65.0; an older
client draws the block plain.

Nothing is persisted across a reconnect. Send the marks again on join.

Marks are kept per world: a position is read in the world the player is in when it
arrives, and drawn only there. Send a player the marks for the world they are in (on join
and after a change of world), and they keep those of the world they left for when they
come back.

## A block that glows in part

The game turns smooth lighting off for the whole of any block that gives off light. For a block made
of a lamp and something plain, name it by shipping
`assets/<its namespace>/pandorical/shaded/<block>.json` holding `{}`: each part is then shaded as its
own model says, so a torch (`"ambientocclusion": false`) stays flat and the slab under it matches the
slabs beside it. New in 15.65.0.

## Context models

A block can be drawn differently for what stands beside it. Each case is a provider that names
the extra models it wants (found by scanning, so nothing is loaded that nobody shipped), says
which blocks it covers, and picks one at render time. A covered block's model is wrapped, and the
wrapper picks as the Fabric renderer asks it for its quads with the world and position in hand,
so it works under any renderer that implements that, vanilla's and Sodium's alike; a hook into
vanilla's own chunk compiler would be passed over by Sodium, which builds chunks its own way.
Eight ship today.

A model a provider picks has no blockstate to turn it, so where one model serves every facing the
provider turns it: the file is baked once, and its quads turned about the vertical axis as they
are drawn (`Turned`), the way a blockstate's `y` does without uvlock - positions, normals and
faces turn, texture coordinates stay. Baking a turned copy per facing instead made moredoor's mega
doors alone tens of thousands of baked models. The registrar hands back one key per model and
state however often it is asked, so a provider that asks per facing still bakes once. Models
below without a facing in their name are drawn facing the way vanilla's own blockstate draws that
block at `y` 0, and turned from there.

A framed piece can be fitted to its place the same way (`Sliced`): baked once with its whole frame,
it is cut along an axis where the frame meets the middle, a side of the frame the place does not
keep is dropped, and the middle is stretched over the room it leaves, texture coordinates kept -
the stretch a sheet's interior across a wider span always was. A quad goes with the part its middle
lies in, one in the plane of a cut with the frame, so a piece must not have a quad straddling a
cut. The banks below build a block from a few such pieces where they once took a whole model per
position.

**Rail diagonals.** A run of alternating curved rails is drawn as the straight diagonal it stands for. The
client swaps a curve's model for a chord when a connected neighbour is the same bend turned half
round; two curves making a U-turn keep their bends. The chord models come from whichever mod
ships the rail, named `<block>_diagonal_<se|sw|nw|ne>` beside its block models
(`<block>_on_diagonal_...` for a powered state). Where a run meets a straight the two share one
bend: the run's last chord takes `<block>_diagonal_<se|sw|nw|ne>_<n|e|s|w>`, eased toward the
straight beyond that face, and the straight takes `<block>_diagonal_end_<ne|nw>`, modelled for a
diagonal arriving through its south face and turned for the others. A slope shares the bend the
same way with `<block>_diagonal_<rise|fall>_<ne|nw>`, for a diagonal arriving at its foot or its
top. A rail without them keeps its bend. Any block whose `shape` property holds rail shapes is a
floor rail here, so a server-defined stand-in qualifies as readily as vanilla's.

Track on a wall or a ceiling says how it lies in `pandorical/rails/<block>.json` in its namespace:
`diagonals`, the model name its diagonal models sit under (a floor rail's, whose models are then
turned onto the face); `keys`, the properties that pick a state; and `states`, from
`key=value,...` to `up`, `exits` and, on a slope, `rising` (the exit going up the incline), all
world directions. A bend off one face onto another gives `bend` (its blockstate `x` and `y`),
`piece` (a name for its kind of bend, `bend` if not given) and `ends` (each an `exit` and the
`up` there) instead, and shares a diagonal's bend with `<rail>_diagonal_<piece>_<0|1>_<ne|nw>`,
drawn in the bend's own model frame for a diagonal arriving at that end. Minecart Mania ships chords for vanilla's four rails and its own, and
describes its wall and ceiling track.

**Joined fence gates.** A gate with the same gate beside it on its line, or below it, takes a
joined model, named `<gate>[_wall][_open]_join_<left|right|both|none>[_stacked]` (`none` for
a gate joined only below), turned to the gate's facing as vanilla's gate blockstate turns it.
Moredoor ships them for every vanilla gate.
A lone gate marked `BlockMarkApi.GATE_HINGE_LEFT` or `GATE_HINGE_RIGHT` opens as one leaf,
`<gate>[_wall]_open_swing_<left|right>[_stacked]`.
A gate's outline and collision have to agree with what is drawn, and both sides compute them, so
the reading is public: `BlockMarkApi.gateSide(level, pos)` is the post a gate hangs from (`left`,
`right` or null), and `BlockMarkApi.gatePiece(level, pos, state)` is an open wide gate square's
piece of the leaf (`hinge`, `hinge_tip`, `seg`, `tip` or null), the same rule the client draws by.
Both read marks through `blockMarks().isMarked(BlockGetter, pos, mark)`, which answers on either
side: a server level's own marks, or on a client what its server has told it. Since 15.45.0.

**Door banks.** Doors of one kind hung on the same side and filling a rectangle are drawn as
one door: frame round the outside, sheet across the inside, one handle. A door ships ten pieces,
drawn as vanilla's door models are at `y` 0. `<door>_mega_<bottom|top>_<left|right>` is a leaf
with both stiles, for a leaf off the bank's edge row, and `..._edge` the same on it (the bottom
row for a bottom half, the top row for a top), with its outer rail. `left` and `right` are the
sheet's hand: a left-hung door shut and a right-hung one open read the sheet as painted, the other
two mirrored, as vanilla's templates do. Each leaf's body is cut across the model's z at 3 and 13
pixels, keeping a stile only on the bank's outer edge; the middle stretches over the rest.
`<door>_mega_bottom_<left|right>_handle` is laid over the swinging leaf of the bottom row, unless
the bank slides. All are turned by vanilla's door rotation for the facing and swing. A leaf marked
`BlockMarkApi.DOOR_DETACHED` is left out of any bank, and leaves marked `DOOR_SLIDING` bank only
with each other. Moredoor ships them.

**Trapdoor banks.** Trapdoors of one kind lying in one plane and filling a rectangle are one
hatch or shutter. A trapdoor ships nine pieces for each state (`bottom`, `top`, `open`), in the
sheet's terms: u runs along the model's x, v along its z lying flat and down its y standing open,
and l, r, t and b are its u=0, u=16, v=0 and v=16 sides. `<trapdoor>_mega_<state>` is the sheet's
broad faces with the whole frame, cut on both axes at 2 and 14 pixels to keep only the sides on
the rectangle's edge. The slab's thin edges are not stretched, so a tile takes them in the cut for
the sides it keeps: `<trapdoor>_mega_<state>_rims_u_<x|l|r|lr>` along u, and
`<trapdoor>_mega_<state>_rims_v_<x|t|b|tb>` along v. An open tile's pieces are drawn as vanilla's
open trapdoor facing north and turned to its facing. Moredoor ships them.

**Door jambs.** A door with a fence connecting on its left or right takes a model with a
post where the fence arm arrives and rails across to the panel, named
`<door>_<lower|upper>_<hinge>[_open]_jamb_<left|right|both>`, drawn facing east and turned
to the door's facing. A model with the facing in its name, `..._jamb_<side>_<facing>`, is taken
as it is where it exists. Moredoor ships them for the wooden doors and iron.

**Hung from a slab.** A ceiling-mounted block under a top slab would float half a block below
it; a block that ships `<block>_hung_<facing>[_on]` takes that model there. Lever Torch ships
them for its torch and vanilla's lever.

**Connected faces.** Glass beside the same glass drawn as one sheet: the frame is left off every
edge where the same block stands beyond it. This one assembles its model from pieces rather than
picking one whole, so a block ships a handful instead of one per neighbour pattern. A full block
ships `<block>_connected_<face>`, each face without a frame, and `<block>_connected_<face>_<toward>`,
the frame along one edge of one face, laid over that face. No edge is framed where the same block
carries on beyond it, or where the surface folds inward or outward round it into more of the same.
Of the edges left, one where the same block still touches beyond either face, by an edge or a
corner, is an odd corner of a larger shape: it takes `<block>_connected_<face>_<toward>_faint`
instead, when the block ships one. A box keeps its outline at full strength; a sphere's steps are
faint. A pane (any `IronBarsBlock`) ships vanilla's four pane parts without their caps as
`<pane>_connected_<side|side_alt|noside|noside_alt>`, each with `_top` and `_bottom` frame strips,
the arms also with `_end` and `_cap_<up|down>`, and the post's caps as `<pane>_connected_cap_<up|down>`;
they are turned as vanilla's pane multipart turns its own. A face, or one of the four pane parts,
may also ship `_bare`, the same without its streaks: a joined sheet draws that on all but one face
in five, spread a knight's move apart, while a block standing alone keeps its streaks everywhere. A
frame piece must repeat the faces it lies on exactly, vertex for vertex, or it fights them for depth
instead of landing on top. Better Glass ships them for every vanilla glass and pane.

A connected block may also frost over at its edges where it is cold and daylight reaches it, on land
and aboard a structure drawn at full size. `pandorical/connected/<block>.json` in its namespace names
the pieces, `{"frost": "<namespace>:block/<name>"}`, so many blocks can share one set. Beside every
frame piece goes its frost, `<name>_<face>_<toward>[_faint]`, or for a pane
`<name>_<side|side_alt>_<top|bottom|end>` and `<name>_<noside|noside_alt>_<top|bottom>`. Where it
snows, a corner takes a piece more: `<name>_corner_<face>_<toward>_<beside>`, the two edges in
`Direction` order, or `<name>_corner_<side|side_alt>_<top|bottom>`, except on a window one
block across, which the corners would fill. Any piece may ship `_2`, `_3` and
on, one picked per block by position. Biomes at a base temperature of 0.3 or under count as cold.

**Strands.** A web strung between whatever holds it. A side holds the block when the same block
carries on beyond it, or when what stands there is anything solid (a face, a fence post, a wall,
bars); a block held on no side keeps its own model. Held on one side only
it is small: a tuft hanging from above, `<block>_strand_tuft_<x|z>`, or a web lying flat against
the floor or wall holding it, `<block>_strand_hug_<side>`. Tucked into a corner, two solid sides at
right angles and nothing else holding it but more web along that corner, it is one sheet across
the corner at 45 degrees, `<block>_strand_corner_<a>_<b>`, so a run of webs along the foot of a wall
is one sheet. Filling an open rectangle up to four blocks a side, clear in front and behind and
held from outside along at least two edges, a web is its share of one orb across the rectangle:
`<block>_strand_orb_<x|y|z>_<width>x<height>_<across>_<up>`, counted from the rectangle's low corner
along the sheet's two axes (z then y facing x, x then y facing z, x then z facing y); every block of
one orb takes the variant its corner picks. Otherwise it is one flat sheet through its middle, upright wherever an upright
sheet has two sides to hang between and level only where none has (a level sheet sits at eye height,
and seen edge on it is a streak), drawn whole for those sides:
`<block>_strand_sheet_<x|y|z>_<sides>`, the sides named in `Direction` order, such as
`cobweb_strand_sheet_z_down_west_east`. Held from above and not below it hangs, and takes
`..._hanging` instead where shipped. Any piece may ship `_2`, `_3` and on, one picked per block by
position, so a big web does not repeat. Better Webs ships them for the cobweb.

## Keybinds

Server-declared rebindable keys. Your mod claims a slot from a fixed client-side pool and
ships zero client code. A keybind reports its press through `onPress`; a handler that needs
the other edge, a handbrake or anything held, overrides `onRelease` too.

```java
// At mod init, before players connect. Key codes are the game's own table, which is
// neither GLFW's nor ASCII's: KeybindApi.letter gives the code for a letter.
PandoricalApi.keybinds().register("mymod:action", KeybindApi.letter('G'), "Do The Thing",
    player -> doTheThing(player));
```

Two slots come pre-bound: slot 1 to G, slot 2 to B. Naming one of those keys claims that slot
if it is free; any other key gets an unbound slot, and `bindByDefault` puts the key on it once
per client. The display name appears in the client's controls
screen under category "Pandorical", and a rebind persists in `options.txt` like any other
key. Presses arrive on the server thread, validated and rate-limited.

The pool is fixed at 16 slots (`KeybindPool.MAX_SLOTS`) because the options system only accepts
keybind registration during client startup. Unclaimed slots are inert and send nothing. A client
older than the current pool reports how many slots it carries, and the server says in its log
which claim falls off the end rather than binding a key nobody can press.

## Pointing

Pandorical's own: a player presses its key (Z by default, rebindable, under Pandorical) or runs
`/point`, the server traces their look out to 64 blocks, and whatever it meets, a mob before the
block behind it, is outlined in dust for everyone in range for three seconds, with a line from the
player to it at first. All of it is particles every client draws. One point a second per player.
The server setting `pointing` (on) turns it off.

The colour is vanilla's: `Pointing.colorOf(player)` is the player's team colour, else the colour of
their display name, else white. A mod that wants a player's colour for something of its own can
call it rather than inventing a setting.

## Action menus

A grid of buttons the player opens with one key. Your mod suggests a menu, or suggests single
buttons for menus the player builds themselves; the client owns both, and everything a server
offers is rebuilt from scratch on every join.

```java
// At mod init. A button either runs a command or presses one of your keybinds.
PandoricalApi.actionMenus().suggestMenu("mymod:arena", "Arena", List.of(
    ActionMenuApi.Button.runs("minecraft:iron_sword", "Queue", "arena queue"),
    ActionMenuApi.Button.presses("minecraft:feather", "Leap", "mymod:action")));

// Or offer one button for the player to put wherever they like.
PandoricalApi.actionMenus().suggestButton(
    ActionMenuApi.Button.runs("minecraft:paper", "Home", "home"));

// Or, for the one thing your mod is the way into, a button on the first page J opens.
PandoricalApi.actionMenus().suggestTopButton(
    ActionMenuApi.Button.runs("minecraft:book", "Learning Blocks", "learn"));

// Or, when that way in is a whole menu, the menu itself at the head of the first page.
PandoricalApi.actionMenus().suggestTopMenu("mymod:lessons", "Lessons", List.of(...));
```

An icon is an item id, or `sprite:` and a GUI sprite's id for a picture of your own:
`sprite:mymod:emote/love` draws `assets/mymod/textures/gui/sprites/emote/love.png`, which goes to the
client with your mod's assets. Particle Emote's buttons wear the particles they throw this way.

The grid draws icons alone; the label only shows when the pointer rests on a button, so the icon is
what a player reads. Two buttons in reach of each other wearing the same thing for different jobs
read as one. The suite's menus keep a few icons to one meaning each: a player head is "pick
somebody", a skeleton skull is "take somebody off", a chain and a tripwire hook are lock and unlock.

A command for somebody takes a placeholder, and the button asks who by face before running it:
`{player}` picks one (`"tpme ask {player}"`), and `{players}` ticks several and runs the command
once for each (`"chest-lock share {players}"`). Nobody types a name.

A button whose command the player is refused for want of permission is left off for them, and a
menu left with no buttons is left off whole: an op-only literal in your tree is the whole gate, with
nothing to declare. Only a refusal hides a button. A command that merely fails to parse, a stray
word or a typo, still shows and fails when pressed, as it always did. The menus a player was offered are
decided at join, so an op given or taken away sees the change on their next join.

A first-page button sits on **Menus** itself, ahead of the menus, rather than a page down in
**Server**. Every one crowds the menus, so keep it to the one thing a player opens the menus for.
A top menu is the same idea for a mod whose way in is a handful of buttons: it leads the menus on
the first page. The rest of the first page is in order of name, then **Server**, then **Game**.

A suggested menu is the server's: the player can give it a key but cannot edit it, and it is gone
the moment they leave. A suggested button goes on **Server**, after Pandorical's own pages and any
promoted keys. Every suggested button, in a menu or not, is also in the editor's **Add what this
server offers...** list, for a player putting together a menu of their own.

Do not suggest a key. The field exists, but a key the game already uses is refused on the client,
and the player reaching the menu through the one key that opens all of them is the design. Anything
a player does constantly already has a key; action menus are for the useful and less common.

The mods screen puts an **Add** button beside every command your mod lists that takes no arguments,
so anything reachable by `CommandHelpApi` is one press from being a button. A command whose usage
has a slot in it - `<name>`, `[page]`, `(here|there)` - gets no button, because a button sends one
fixed string and leaves nowhere to type the rest.

An older client never registers the channel, so it is sent nothing and shows no Add button. There
is no version to check and nothing to update.

## Buttons on another mod's page

A mod that has something to offer about other mods, such as a demo of each, puts a button on their
pages of the mod menu, beside the mod's name. It is asked for every time a page is laid out, for the
player looking at it, and answers null for a page it has nothing for:

```java
PandoricalApi.modPages().button((player, modId) -> hasDemo(modId)
    ? new ModPageApi.Button("Play demo", "A small level of your own", "pvp demo " + modId)
    : null);
```

Pressing it closes the mod menu and runs the command as the player, so the command's own checks
decide. The command is asked for again on the server at the press, never read back from the client.
Buttons line up right to left after Disable and give up before taking more than half the name's row.
On a client without Pandorical's screens they are buttons on the mod's page form.

## Buttons on the game's own menus

A button on a container screen the game already has, such as the cartography table's:

```java
PandoricalApi.menuButtons().add(MenuType.CARTOGRAPHY_TABLE, new MenuButtonApi.MenuButton(
    Identifier.fromNamespaceAndPath("mymod", "map"), "minecraft:filled_map", "World map", 149, 14,
    (player, menu) -> true,                  // offered, asked as the menu opens and again on a press
    (player, menu) -> {
        player.closeContainer();             // hands back what was left in the menu
        openMyScreen(player);
    }));
```

It is one of the game's own buttons, so Tab, a pad and the narrator reach it. A press is taken only
for the menu still open and still in reach. Clients older than 15.63 see no button. The player's
inventory has its own, on `playerInventory()`.

## Notices

A question put to one player, waiting in a tray rather than scrolling past in chat. **This is not
a toast**: it is for something that needs an answer, and it stays until it gets one or runs out.

```java
// id, kind, icon, what it says, the choices, and how many seconds it waits.
PandoricalApi.notices().offer(player, new NoticeApi.Notice(
    tradeId, "mymod:trade", "minecraft:emerald",
    who + " wants to trade with you",
    List.of(new NoticeApi.Choice("accept", "minecraft:lime_dye", "Accept"),
        new NoticeApi.Choice("decline", "minecraft:barrier", "Decline")),
    60));

// Answered gives you the choice id; expired means it left without one.
PandoricalApi.notices().onChoice("mymod:trade", (who, id, choice) -> settle(who, id, choice));
PandoricalApi.notices().onExpiry("mymod:trade", (who, id) -> cancel(who, id));
```

A request from one player to another, a teleport or a follow, should stand as long as every other
mod's do: pass `PandoricalApi.notices().requestSeconds(server)` as its seconds, which is one setting
on Pandorical's page rather than one per mod.

Register `onExpiry` if a notice going unanswered means anything to your mod. A notice leaves
without an answer three ways - it runs out of time, it is pushed out by newer ones once a player
has more than eight waiting, or the player logs off - and all three call that handler. Without it
your mod waits for a reply that is not coming.

Offering the same kind and id twice replaces the first rather than adding a second, so an impatient
caller cannot fill somebody's tray.

## What changed since last time

A player who was away comes back to a server that moved on without them, and nothing ever says so.
Declare what a version of your mod changed, and they are told on the way in.

Ship a `pandorical.changelog.json` in your resources. **No code, and no dependency on Pandorical**
- a mod gets this by having the file:

```json
{
  "overview": ["Amethyst doors you can lock to everyone but the people you build with."],
  "versions": {
    "1.3.0": ["Growing a shared geode now asks everyone in the cluster."],
    "1.2.0": ["Geodes can be shared with the people you build with."]
  }
}
```

`overview` is the brief, `versions` is the changelog, and either may be one string or a list of
them. The file is read once, after every mod has initialised.

Declaring in code does the same and wins where both exist, for anything worked out at runtime:

```java
// At mod init. Order does not matter.
PandoricalApi.changelog()
    .note("amethyst-door", "1.3.0", "Growing a shared geode now asks everyone in the cluster.");
```

Write it for the player, not for the commit log. *"Geodes you share now ask everyone before
growing"* is worth reading; *"refactor GeodeCommands, bump deps"* is not.

Note only what changes something in the game: behaviour, items, blocks, screens, text a player
reads, a fix. A rebuild, a version bump, test or build changes, readme or description edits, the
mod menu icon, store-page assets and rewording an earlier note change nothing a player can see, so
they get no note. A release with nothing to say gets no entry, and Pandorical shows the two version
numbers instead.

Pandorical works out which mods a player has not seen by comparing what is running now against what
was running the last time they joined, kept per player in the world save. A player away for three
releases is shown all three notes, oldest first. Versions are compared as versions, so a note is
never shown to somebody who was already here for it; where a version will not parse as one, only
the note for the version actually running is shown.

**A mod that declares nothing is still reported**, as the two versions it moved between. That is the
fallback rather than the feature: a version number tells a player something changed and nothing
about what, which is better than silence and worse than a sentence.

Nothing is shown to a player joining for the first time - there is no "since" for them, and forty
mods introducing themselves is not a welcome. Nothing is shown when nothing has changed, either.

It arrives as a notice, so it waits in the tray rather than scrolling past in chat, and answering it
opens a screen grouping the changes into what is new, what changed and what is gone.

The same notes are also a **Changes** tab on the mod's own page in `/pandorical mods`, newest first,
with the running version marked. The notice is a moment and is gone once answered; the tab is the
copy that stays, for anyone who dismissed it or joined after it.

## The brief

What your mod is, for somebody meeting this server for the first time. One pass over everything
running, offered once, ending with a way into the mods screen for whoever wants more.

The same `pandorical.changelog.json` carries it, under `overview`, so a mod declares both in one
file and writes no code:

```json
{ "overview": ["Amethyst doors you can lock to everyone but the people you build with."] }
```

Or in code, which wins where both exist:

```java
PandoricalApi.brief().overview("amethyst-door",
    "Amethyst doors you can lock to everyone but the people you build with.");
```

One or two lines. This is the paragraph before the readme, not the readme: a player who wants the
rest is one press from it at the end of the brief, and a mod that explains everything here is
explaining it to somebody with no idea yet which parts they will care about.

**Saying nothing is fine.** A mod with no overview is described by the summary already in its own
`fabric.mod.json`, so the brief is never a list of names with gaps in it. Declaring one replaces
that summary for a mod that would rather say it in its own words. A mod with neither is left out
rather than listed blank.

It arrives as a notice, so it waits rather than taking somebody's first minute. It is counted as
read when it is shown, from the notice or from `/pandorical brief`, and offered again on each visit
until then; "Not now" puts it off, it does not settle it.

**Headings.** A mod names the heading it is listed under with `group` in the same file:

```json
{ "overview": ["..."], "group": "Building" }
```

or `PandoricalApi.brief().group("amethyst-door", "Building")`. Named headings come first, by name;
then **More**, for mods that wrote an overview and named no heading; then **Under the hood**, where
a mod with no overview of its own lands by itself, so libraries and performance mods stay out of
the way. Within a heading, mods keep the mods screen's order, alphabetical by name: there is no way
to rank them, deliberately, since a new player has no idea yet what matters to them. A heading is
plain text, matched without regard to case, so two mods that write "Building" and "building" share
one. A suite's mods do best agreeing on a short list of headings between them.

**The readme behind it.** The brief's last press, and each mod's page in the mods screen, open the
`README.md` your build packs into the jar (as `README_<archives name>.md`, beside the licence). A
readme has two readers: a player in game, and someone deciding whether to install it. Put the
play first and everything else (installing, config files, ops' commands, datapacks, development)
under one `## For server owners` section; a player who is not an operator is shown the readme up to
that heading, and an operator the whole of it. A client-only mod has no server owner, since the
player installs and tunes it, so it puts the same text under `## Setting it up`, cut the same way.
Either heading is matched at level one or two, whatever its case; a `###` of the same words is
part of the play.

**Its docs pages.** A readme kept short as a front page links its reference out to `docs/*.md`, and
those ride in the jar too, beside it as `docs_<archives name>/`, named as the readme is with `docs`
for `README`:

```groovy
from("docs") {
	include "*.md"
	into { "docs_${project.base.archivesName.get()}" }
}
```

On the mods screen each line of the readme that links a page (`[Smoking](docs/smoking.md)`) has an
Open button beside it, and a page links its neighbours (`[Meat](meat.md)`) and the readme
(`[the readme](../README.md)`) the same way; Back retraces the way the player came. A page the
readme as shown never links is listed after it under More pages, so none is out of reach, and
each page is cut at the owners' heading as the readme is. Pictures and links to anywhere else read
as their text, as in the readme. A client's own mods list, from the title screen, shows the pages
after the readme. A client-only mod's pages are not on the server's screen: a client reports its
readme, not its pages.

**The server's own word.** The `README.md` in a server's game directory lets whoever runs it speak
before the mods do, cut at the same heading a mod's readme is: its title and text head the brief,
and the dated items of a `News` section are shown ahead of every mod's in what changed. ender lays
a followed pack's readme there, so a pack speaks for the servers that run it. It is read when the
server starts; the README's For server owners section has its shape. Nothing a mod declares can say
what only the server knows, so this is not an API: it is the operator's file.

## A pack on loan

Some mods put a player's own things aside and hand them a pack that is not theirs: a builder's
materials that are only a view of a shared supply, an arena loadout. While that lasts, say so:

```java
PandoricalApi.loans().register(player -> inMyArena(player)
    ? Component.literal("fighting in an arena") : null);
```

And a mod that moves things into or out of a player's pack some way the game itself does not (a
trade, a parcel, a command that gives or takes, a teleport that brings someone to them) asks first
and refuses with the answer, put to someone: "You can't trade while building at a Miniature Bench."

```java
Component why = PandoricalApi.loans().onLoan(player);
if (why != null) { /* refuse, and say why */ }
```

Anything taken out of a pack on loan is made from nothing, and anything put in is lost when the
loan ends. Lenders are asked often, so answer cheaply; one that throws is logged once and skipped.
New in 15.35.

## Side trips

A player can step out of one mod's world into another's meaning to come back: from an arena demo
into a Miniature Bench's workshop. Both may hold the player's own things aside, so neither may hand
anything back while the other still holds them. The world stepped out of lets it, and calls the
player back before it ends:

```java
PandoricalApi.sideTrips().permit(player -> inMyDemo(player));
// Gone from my world: only left if no host holds them.
if (!PandoricalApi.sideTrips().away(player)) endVisit(player);
// Ending a visit: back from any side trip first, then hand things back.
PandoricalApi.sideTrips().callBack(player);
```

The mod stepped into refuses anyone from such a world unless `mayStepAside(player)`, and says who
it holds, sending them back on request with what they carried in, before `sendBack` returns:

```java
PandoricalApi.sideTrips().host(new SideTripApi.Host() {
    public boolean holds(ServerPlayer player) { return inMyWorld(player); }
    public void sendBack(ServerPlayer player) { returnThem(player); }
});
```

Hooks are asked often, so answer cheaply; one that throws is logged once and counted as no.
New in 15.39. A mod holding players on a visit registers a [keeper](#realms-and-visits) as well,
whose `letsStepAside` counts as a permit and whose `leave` calls side trips back first.

## Realms and visits

Several mods take a player into a world of their own and hand them back what they carried on the
way out: an arena, a classroom, a workshop, a dream. Three things are shared so they agree with
each other, and so nobody keeps a list of other mods' namespaces.

**What kind of world a dimension is.** Register your dimensions once, at init, with the traits the
rest of the suite needs to know about:

```java
PandoricalApi.realms().register(RealmApi.Realm.covering(MyMod.id("arena"), Component.literal("an arena"),
    Set.of(ARENA_OVERWORLD, ARENA_NETHER), RealmApi.Trait.HOLDS_PACK, RealmApi.Trait.DOORS_ONLY, RealmApi.Trait.EPHEMERAL));

// Anybody: is this a world that holds people's things aside? (mail refusing to deliver, a home not set there)
if (PandoricalApi.realms().has(level, RealmApi.Trait.HOLDS_PACK)) return;
```

`HOLDS_PACK` holds the player's own things aside, `DOORS_ONLY` is entered and left only by its own
way, `SEALED` takes nothing in or out (mail, parcels, other mods' doors), `EPHEMERAL` throws its
ground away. `of(dimension)` gives the realm or null; `covers` is asked often, so answer cheaply.

Pandorical enforces only `DOORS_ONLY`. The rest are for each mod to check, `SEALED` included: a
mod that sends, trades or carries asks. About a player, one call covers both ways of being shut
off, a sealed realm and a [gate](#gating-play), since a gate's pen need not be a realm at all:

```java
if (PandoricalApi.isClosed(player)) return; // held at the gate, or in a SEALED realm (new in 15.47)
```

About a world (a portal's far end, where a trip lands), ask `realms().has(level, RealmApi.Trait.SEALED)`.
A mod with exceptions of its own asks `isHeld` and the realm separately.

**The pack put aside.** `Pack` is what a door takes and the way out hands back, and `Home` is
where it puts them down:

```java
Home home = Home.of(player);
Pack pack = Pack.take(player, EnumSet.allOf(Pack.Part.class)); // snapshot, and those parts emptied
// ...the visit...
home.lead(player);                                             // back where they stood (new in 15.64)
pack.restore(player, true, stack -> stack.is(PRIZE));          // theirs back, the visit's own cleared but prizes
```

Use `lead`, never a teleport to the home's coordinates: a home written down on a ship's deck is a spot on
that ship, and `lead` finds her wherever she has sailed, holds them weightless until her deck is under
them, and sets them on the ground, the water or at spawn if she is gone. A mod with ships answers
`SailingApi.Provider.mooredUnder` so a deck in port, which is only blocks, is known for hers.

The parts are `INVENTORY`, `HANDS` (the pointer and the 2x2 grid, handed back into the pack),
`ADDED_SLOTS` (the slots other mods add through `playerInventory()`), `XP`, `EFFECTS`, `VITALS`
(health, hunger, air, burning: a visit is not a free heal), `GAME_MODE` and `FLIGHT`. A window left
open is closed first, so a crafting table's grid goes aside with the rest.

Keep the pack in your own attachment, beside the inventory it came out of, so one save holds both.
`Pack.mapCodec(itemsField)` inlines it into your record with the field names the suite's mods
already use (`stash` or `kit` for the items; `added`, `experience`, `effects`, `vitals`,
`game_mode`, `may_fly`), so a mod moving onto it reads the visits it saved before. One item that
will not read comes back as a paper stand-in naming it, written back exactly as saved; an effect
that will not read is left out; neither costs the rest.

**The visit, and the way out of it.** Say who you hold, and how they leave:

```java
PandoricalApi.visits().register(new VisitApi.Keeper() {
    public Identifier id() { return MyMod.id("arena"); }
    public boolean holds(ServerPlayer player) { return Visit.of(player) != null; }
    public boolean leave(ServerPlayer player, VisitApi.Reason why) { return Travel.takeOut(player); } // done before it returns
    public Component refuseTeleport(ServerPlayer player, ServerLevel to, Vec3 at) {
        return holds(player) ? Component.literal(player.getGameProfile().name() + " is in an arena. Leaving is its own step: /pvp leave") : null;
    }
    public boolean mayCross(ServerPlayer player, ServerLevel to) { return Access.admin(player); }
    public boolean letsStepAside(ServerPlayer player) { return inDemo(player); }
});
```

A mod with somewhere a player has to be that outranks the visit (lessons, waking) does not ask
which mod holds them:

```java
switch (PandoricalApi.visits().leave(player, VisitApi.Reason.OUTRANKED)) {
    case LEFT, NOT_HELD -> startLesson(player);
    case REFUSED, DEAD -> tryAgainLater(player);
}
```

`leave` calls side trips back first (`sideTrips()` hosts, then keepers that do not `letsStepAside`),
then the outer keeper, and stops at the first refusal, so nothing is handed back from under a
visit still holding them. A dead player is `DEAD`: what goes into a body is lost at the respawn,
where each keeper ends its own visit. `heldBy(player)` names the innermost keeper. A keeper that
`letsStepAside` counts as a `sideTrips().permit`.

**The edge holds.** No teleport crosses into or out of a `DOORS_ONLY` realm: `/tp` fails with the
reason, any other mod's `ServerPlayer.teleport` returns null and the player is told on the action
bar. The reason is the first keeper's `refuseTeleport` (asked on every realm's edge, held or not),
or else one naming the realm; any keeper's `mayCross` lets it through.

Out of one, a player held on a visit they may leave is asked instead of refused: a vanilla dialog,
drawn by any client, titled with the realm's name. "Leave the arena to go to the Overworld at 10,
64, -3? Your things come back as they do when you leave by its own way." [Leave and go] [Stay]. Moved
by someone else, it reads "Alex wants to bring you to ...", and whoever sent the `/tp` is told
"Asked Steve to leave the arena first" where the command used to fail. Leave and go is
`leave(player, PLAYER)`, then the same teleport made from wherever the way out set them down;
Stay, or closing it, changes nothing. A teleport into a doors-only realm, or out of one into
another, is refused as before.

A keeper that will not let a player go (a pen held until a password, a jail) says so up front, and
its players get the plain refusal, never a choice that would fail:

```java
public boolean mayLeave(ServerPlayer player, VisitApi.Reason why) {
    return why == VisitApi.Reason.OPERATOR || !Gate.isWaiting(player); // as leave() answers, without leaving
}
```

A mod blocking a move of its own offers the same:

```java
if (!PandoricalApi.visits().offerLeave(player, Component.literal("your home"), now -> goHome(now))) {
    player.sendSystemMessage(Component.literal("You can't get there from here"), true); // held, and not let go
}
```

`afterLeaving` gets the player as they are once out. One offer stands per player: a new one replaces
it, and it lapses after a minute or at any change of world. Its answer is believed only for that
offer, from that player, so a forged or stale click does nothing.

Your own way in and out goes through the door:

```java
PandoricalApi.visits().throughDoor(() -> player.teleport(trip));
// Moving someone your own way? Ask first.
Component no = PandoricalApi.visits().teleportRefusal(player, level, spot);
```

**Told after the move, never during it.** For a player who left by a way you did not see:

```java
PandoricalApi.visits().onLeftRealm((player, realm, from, to) -> {
    if (realm.id().equals(MY_REALM) && !inMyWorld(player)) handBack(player);
});
```

`onLeftRealm` and `onEnteredRealm` run once the tick of the move is over, with the player looked up
again. Turning a player round from inside the level change itself sends them through again with the
tail of that teleport, recursing into a StackOverflowError that once took a server down; this is
the one place that waits it out, so a listener may teleport freely.

Hooks are asked often, so answer cheaply; one that throws is logged once and counted as no. All of
it is server-side, and needs nothing new on the client. New in 15.46.

## Dreams

A player who sleeps sometimes wakes somewhere else, their pack put aside, and comes back to their
bed with it, keeping only what the dream lets them. A mod brings the dream (a dimension, where to
land, what comes back, what happens there); Pandorical rolls for it, takes the player in, holds
them, and wakes them, the same way for every dream on the server.

```java
PandoricalApi.dreams().register(new DreamApi.Dream(
    MyMod.id("islands"), Component.literal("Floating islands"), MY_DREAM_DIMENSION,
    true, 50,                                        // dreamed until an op says otherwise; weight 0-100
    (player, level) -> Landings.arrival(level),      // where they land, or null for nowhere yet
    stack -> stack.is(MyMod.KEEPSAKE),               // all that comes back
    DreamApi.Rules.DEFAULT.nightVision(true),
    new DreamApi.Hooks() {
        public Component arrived(ServerPlayer player, boolean rejoined, Component said) {
            return Component.literal("You are dreaming. Only keepsakes come back. U or /wake to wake.");
        }
        public Component woke(ServerPlayer player, DreamApi.Waking why, List<ItemStack> kept, Component said) {
            return kept.isEmpty() ? said : said.copy().append(" Something came back with you.");
        }
    }));
```

Register at init. Each night a player lies down in the overworld, not a spectator, not held by
any [keeper](#realms-and-visits) or [gate](#gating-play), they are rolled for once (one roll per
12000 game ticks however often they lie down): the server's chance, plus its growth for every night
slept without a dream. Three seconds into sleep one dream is picked by weight among those switched
on, and asked where to land; one with nowhere is put out of the draw and the rest drawn again.
`arrival` is asked only for the dream picked, as they fall asleep, so it may take a little time
finding ground; a night with nowhere to land is a night without a dream.

**Going in** puts aside the inventory, the pointer and crafting grid, other mods' added slots,
the game mode and flight (and effects, unless `keepEffects`) as a [Pack](#realms-and-visits),
with where they stood as a `Home` and the bed they lay in, all in the player's own save.
Health and hunger stay as they lay down. `Rules` sets the game mode dreamed in (survival unless
said; null leaves theirs), flight, night vision for the length of the dream, whether a death
wakes them, and how far below the dream's floor a fall does.

**Waking** comes by the wake key (`pandorical:wake`, U by default), `/wake`, a blow that would
kill (they wake alive, as they lay down), a fall below the floor, a teleport out by anyone, or
`visits().leave(player, OUTRANKED)` from a mod with somewhere they have to be. The pack comes back
with `replace`: what they carry in the dream is gone but for the keepsakes, which come back after
their own things. Woken by key, command, death or fall while it is still dark, they are laid back
in their bed. `hooks.woke` is told why, with copies of what came back, and gives the line for the
action bar.

A dream's dimension is registered as a `HOLDS_PACK` realm, so mail, homes and waypoints treat it
as the suite treats any world that holds people's things. It is not `DOORS_ONLY`: a teleport out
is a waking, which is the way out every dream takes.

```java
if (PandoricalApi.dreams().dreaming(player, ISLANDS)) { /* in this dream, held to its rules */ }
DreamApi.Dream dream = PandoricalApi.dreams().dreamOf(player);       // or null
PandoricalApi.dreams().dreamNow(player, ISLANDS);                    // in now, for a command or a test; null picks by weight
PandoricalApi.dreams().wake(player, DreamApi.Waking.PLAYER);
```

**A dream in the waking world** has no dimension, for one that needs what is there: other players,
their towns. Pandorical rolls, picks, counts the dreamer asleep and hears the wake key and `/wake` as
ever; the mod does the taking in and the putting back, and says whether they are still in it:

```java
PandoricalApi.dreams().register(DreamApi.Dream.roaming(MyMod.id("dream"), Component.literal("Somebody else"), true, 50,
    new DreamApi.Roaming() {
        public boolean ready(ServerPlayer player) { return somewhereToGo(player); }   // false: out of tonight's draw
        public boolean enter(ServerPlayer player, BlockPos bed) { return Mine.begin(player, bed); }
        public boolean holds(ServerPlayer player) { return Mine.has(player); }        // false: woken where they are
        public boolean leave(ServerPlayer player, DreamApi.Waking why) { return Mine.end(player); } // set down where they lay
    }, hooks));
```

Nothing is put aside, no `Rules` apply and there are no keepsakes: what they carry stays their own.
A dreamer who leaves the server is woken first (`leave` with `LEFT`), before they are saved. After a
crash the mod finds its own way to put them back, and Pandorical, finding `holds` false, ends the
dream. New in 15.64.

A dreamer counts as asleep in the world they lay down in: for the vanilla night skip and its
sleeping percentage, and for a night sped up by sleeping. Alone on the server, a dreamer's night
passes as a sleeper's would. It is for that one night: somebody who dreams on past dawn is asleep
there no longer, by day or the night after.

Ops set it all on Pandorical's settings page, under **Dreams**: dreams on or off (off until an op
says), the chance per night, the growth per dreamless night, and for each dream registered, whether
it is dreamed and its weight against the others. The dream's settings are declared as it
registers, so they appear for any dream registered at init.

A mod moving its own dreams onto this hands over what it kept: `adopt(player, Dreamer)` at the
player's join for anyone it had dreaming (from then on Pandorical holds and wakes them),
`adoptNights(player, dry, lastRolled)` for their nights, and `carryOver(server, on, chance, growth)`
for an op's old values, each taken only where Pandorical holds none yet.

Hooks are asked often, so answer cheaply; one that throws is logged once and skipped. All of it is
server-side. New in 15.46.

## Gating play

A mod that holds a player short of play - a pen at the spawn until a password is said, a rules
screen, anything they are kept behind - should say so, and everything Pandorical would put to a
newcomer waits.

```java
// At mod init.
PandoricalApi.heldWhile(Gate::isWaiting);
```

The brief, what changed since last time, and the action menus are held back for as long as any
registered test says this player is held, and delivered the moment none of them do. Held back, not
dropped: the same arrival a second late.

Two reasons it matters. A player being asked for a password does not need a bell, a tray badge and
a list of forty mods over the one instruction they are trying to read. And that list is the whole
inventory of the server, which is not a thing to hand to somebody who has not answered yet.

A gate that is there because a name proves nothing, on an offline-mode server, says one thing more:

```java
PandoricalApi.lockedOutWhile(Gate::isAtDoor);
```

Until it is answered, whoever joined under an operator's name has an operator's permissions, so
Pandorical ignores their keys, inventory buttons, mods menu and presses on any screen but one opened
for them while locked out, such as the gate's own password box. A classroom or a jail knows who it
holds and leaves this alone. New in 15.63.

The other side of the same gate: a mod that says something to a player on the way in, opens
something for them, or moves them (a teleport to where the mod wants them pulls them out of the
pen) asks first, and waits while the answer is yes:

```java
if (PandoricalApi.isHeld(player)) return; // try again on a later tick
```

`onPlayerReady` is a different moment - it means the client has finished its handshake, not that
the player is free to play. A mod can want both.

## Navigable screens

A Pandorical screen builds its UI from server-sent component definitions rather than
vanilla widgets, so on its own it would give keyboard focus and a gamepad nothing to press.
Two things make up for that.

For the keyboard, each button and text field is also a widget in `Screen.children()`, kept
over where it is drawn every frame (`ComponentWidgets`). Tab and the arrow keys walk them in
tree order, Enter or Space presses a button through the same path a click at its centre takes,
and a white outline and the button's tooltip show which one has focus. A move onto one scrolled
out of its scroll panel scrolls the panel until it is in view, so a list is walked to its end;
the game's own focus walk still picks where the move goes. The narrator reads a
button's label, or its tooltip when it is a picture with none. A text field's own `EditBox`
is the widget, so focusing it by click, Tab or the arrows makes it the screen's focus: it
takes typing once Enter opens it, as the game's own fields do, Tab always moves on out of it,
and a controller's on-screen keyboard finds it. A component with keys of its own, such as the
pixel canvas, implements `KeyboardFocusable`: it gets a focus stop of its own, takes keys only
while it has focus, and hands an arrow key back (by returning false) at its edge, so the walk
moves on. Its `narrateUsage` says what the keys do, which the narrator reads after its name.

For a navigator that moves the pointer, `NavigableScreen` (in the common API,
`justfatlard.pandorical.api`) is how a screen says where its interactive parts are:

```java
// Both Pandorical screens, plain and container, implement this; a component opts in by overriding
// isNavigable(), which should be true exactly when it handles mouseClicked.
List<NavigableScreen.NavRegion> regions = ((NavigableScreen) screen).navRegions();
```

A screen that is played rather than clicked, a lock pick's dial or the keys screen, reads held
directions from `HeldInput` (client side): `isHeld(Hold.LEFT)` is true for the player's own
movement key, an arrow key, or anything a mod has `feed`-ed it, as couch-controls feeds the stick.
A screen that reads it says so with `reading(this, true)` while open, and `wanted()` tells a
feeder to stop moving the pointer and feed instead.

A region with a `cell` over 0 is a grid of that many pixels a side, as a canvas is: a
navigator steps the pointer across it a cell at a time rather than jumping to the next region.
A component gives its grid with `navCell()` and, when the grid is smaller than its bounds,
`navBounds()`.

Regions are geometry only, with no activate hook. A navigator moves the pointer onto one
and clicks it through the screen's ordinary mouse path, so vanilla slots, vanilla widgets
and Pandorical components are all driven by one mechanism and none of them need to know
what is doing the navigating. Regions are computed per call rather than cached, because
component geometry is mutable and interpolates for several ticks after a server update.

## Crafting stations

A screen that is a crafting bench can say so, and a recipe book will speak for it:

```java
new ScreenBuilder("my-mod:bench")
    .container(10, true)
    .recipeStation("my-mod:my_category")
```

The category is a registered `RecipeBookCategory` id. Your recipes must return a real
`RecipeDisplay` from `Recipe#display()` and carry that category from `recipeBookCategory()` -
without a display the client cannot see the recipe at all, and without the category a workbench's
book will offer it and then fail to craft it.

Pandorical draws nothing for this. It has no book of its own and no opinion about whose should
appear; it only answers "what is this screen for", through
`PandoricalContainerScreen#getRecipeStation()`, which is what a book needs before it can offer
anything. smart-recipe-book puts a button on any screen that declares one.

Filling the grid is the station's own job. Vanilla's `ServerboundPlaceRecipePacket` is answered
only for menus carrying a recipe book, and a Pandorical menu does not, so a book asks instead with
a screen action on `ScreenApi.PLACE_RECIPE_COMPONENT`; Pandorical resolves the recipe and hands
it to the handler registered for the screen type, which places the ingredients itself:

```java
screens.onPlaceRecipe(SCREEN_TYPE, (player, recipe, useMaxItems) -> { /* check it is yours, fill the grid */ });
```

A station with no handler ignores the request.

## Banner decals

`PandoricalApi.bannerDecals()` lays banner pattern layers flat on a block, per player and
per position, drawn by the client with vanilla's own pattern sprites through the banner's
flag model laid on its back. No base colour is drawn: the block's own texture is the ground,
which is what makes a patterned bed read as a bed. A decal is described from its anchor block
(`toHead`, `lift`, `fromHead`, `length`, `width`), sent with `send(player, decals)`, and cleared
with `clear(player, positions)`, which sends each position with no layers. Clients skip a decal whose chunk is not loaded or whose block is gone. Vanilla clients
see nothing; a mod keeping an item display as their fallback marks the displayed item's custom
data with `BannerDecalApi.HIDDEN_ITEM_KEY` and Pandorical clients leave that display undrawn.

## Building where people stand

A change that puts many blocks down at once, a building, a felled trunk, a ship set down as blocks,
closes on whoever is standing there, and the game leaves them in the wall to suffocate. Make it
inside `makeRoom` (since 15.60.0) and they are stepped out to the nearest clear spot:

```java
PandoricalApi.landing().makeRoom(level, box, () -> placeEverything(level));
```

`box` is everywhere the change may put a block. Only those who were free before and are stuck after
are moved, riders with what they ride. A predicate before the change says who to leave be, for
anybody the change carries with it: Big Boats leaves a ship's own crew.

## World rules, blasts and maps

```java
// Ask for a rule of the world on; an op's choice on Pandorical's page outranks it.
PandoricalApi.rules().rainGrowth(true);
PandoricalApi.rules().unattendedKillXp(true);
// Or ask for one of vanilla's off: an anvil that never refuses work as Too Expensive.
PandoricalApi.rules().tooExpensive(false);

// What an item counts as, for one that carries what it is in its data rather than in what it is.
// Worn, it is gold to a piglin; worn or held, it is each stack the answer gives wherever the game
// asks by item or tag: a carved pumpkin to an enderman's gaze, a turtle shell's breath, an anvil's
// and an enchanting table's enchantments, a sword's sweep. Asked often: answer quickly, and with an
// empty list for what is not yours. The rest (armour, damage, durability) the item carries itself.
PandoricalApi.rules().wornAsGold(stack -> stack.is(MY_ITEM) && MyData.hasGold(stack));
PandoricalApi.rules().wornAs(stack -> stack.is(MY_ITEM) ? MyData.countsAs(stack) : List.of());

// Spare one block in one place from explosions: asked as the blast is about to break what it
// found, so a block put down after it chose its area is asked about too. Keep it cheap.
PandoricalApi.blasts().protect((level, pos) -> MyMarks.get(level).isProtected(pos));

// Whether a player wants to be on maps, their position and their home; works while they are offline.
if (!PandoricalApi.maps().shown(server, player.getUUID())) return;
```

A map should also leave off spectators and invisible players, which `maps()` does not decide.

### Map markers

A place worth a mark on every map (a shared place, a portal, a ship, a village) is published once by
the mod that knows it, and drawn by every map that reads them: Map++'s minimap and Web Map today. A
new kind shows on both without either knowing the mod it came from. Since 15.47.0.

```java
// The provider: a kind, how a map that has never heard of it draws it, and where they all are now.
PandoricalApi.maps().markers(
    new MapMarker.Kind("mymod:camp", "Camps", 0xFFFFAA00, "minecraft:orange_banner"),
    server -> Camps.all(server).stream()
        .map(camp -> MapMarker.at("mymod:camp", camp.id(), camp.dimension(), camp.x(), camp.z(), camp.name())
            .about(camp.owner())                    // gone from maps while the owner hides from maps
            .onlyFor(camp.members()))               // or leave this off: everyone may see it
        .toList());
PandoricalApi.maps().markersChanged("mymod:camp");  // a change worth showing before the next asking

// A map: what this player may see, or what anyone may.
List<MapMarker> mine = PandoricalApi.maps().markersFor(player);
List<MapMarker> everyones = PandoricalApi.maps().markersForEveryone(server);
MapMarker.Kind kind = PandoricalApi.maps().markerKind(marker.kind());

// An area no map may mark.
PandoricalApi.maps().hideMarkers((dimension, x, z) -> MySecrets.covers(dimension, x, z));
```

- **The source is asked on the server thread, at most every five seconds**, for every marker of its
  kind in every dimension, and its answer kept until then. It must not read files or load chunks:
  keep the places in memory and answer from there. A source that throws has no markers until it
  answers again, and is logged once.
- **Pandorical applies the rules every map owes**, so a map cannot forget one: a marker `onlyFor`
  some players reaches nobody else; one `about` a player is left off while they have turned off
  "Show me on maps"; one inside an area a hider covers is on no map (a hider that throws hides what
  it was asked about); and a player still held at the gate (`heldWhile`) is given none.
- **A map anybody can read** (a web page) reads `markersForEveryone`, which leaves out every marker
  meant for some players only.
- **The icon** is one of vanilla's map decoration sprites by id (`minecraft:red_banner`,
  `minecraft:plains_village`, `minecraft:target_point`), drawn the way vanilla draws a banner on a
  map; null, or a name the client has no sprite for, draws a small square in the marker's colour, or
  its kind's.
- **On a HUD map**, the minimap's `ComponentType.MAP`, the markers go as `PROP_MAP_MARKERS`:
  `decX,decZ,colourARGB,icon` entries, semicolon-separated, in map decoration units. A client older
  than 15.47.0 draws none.

## Programs and workers

Copper Golem Workers' program language runs on any body a mod gives it: a copper golem, an NPC, anything a `LivingEntity` can be. The program is plain data (`justfatlard.pandorical.program`: `Program.parse`, `print`, the steps), testable without the game. The `Runner` carries one out, a step a tick, and decides everything: what to look for, where to walk, when a step is done or the run has failed. The body only answers how it moves, as a `Worker`:

```java
final class RobotWorker implements Worker {
	public LivingEntity body() { return robot; }
	public @Nullable UUID owner() { return robot.ownerId(); }       // whose rights it works with; null for nobody's
	public BlockPos home() { return robot.home(); }                   // where a failed run sends it to start over
	public void walkToward(BlockPos pos) { robot.pathTo(pos); }       // asked every tick: keep walking, do not re-plan each time
	public void walkToward(Entity target) { robot.pathTo(target.blockPosition()); }
	public void lookAt(BlockPos pos) { robot.face(pos); }
	public void stand() { robot.stopMoving(); }
	public @Nullable BlockPos pathEnd(BlockPos pos) { return robot.whereAPathEnds(pos); } // null for no way
	public void failed(String why) { robot.lastFailure = why; }      // "step 3 (put any into nearest chest): ..."
}

Runner runner = new Runner(new RobotWorker(robot));
// every server tick, while it has a program:
runner.tick(level, program);
// when something else takes over the body:
runner.stop();
```

The defaults cover the rest, and a body overrides only what it does its own way:

- `hold(stack)` puts a stack in its hand. A golem also marks it to drop if it dies.
- `rest(ticks)` after a failed run: return true if the body rests on its own (a golem's brain cooldown); otherwise the runner stands it still that long.
- `is(word)` answers condition words the runner does not know, a golem's `exposed` and `oxidized`.
- `handles(step)` claims a step the body carries out itself, a golem's `sort`. While `awaitsWorker()`, the runner waits, and the body calls `stepDone()` or `stepFailed(level, why)`.
- `say(text)` speaks a `say` step. False, the default, fails the run: a golem cannot speak.
- `lookAt(entity)`, `showOpen` and `closed` for turning to a creature and for lid animations.

Haste on the body speeds its breaking as it would a player's (new in 15.59). Walking is the body's own, so whether Speed counts is too: an NPC and a golem both go by the movement speed attribute.

What a worker may open or break is its owner's right, asked by id, so it works while they are offline and never with an operator's pass. Vanilla's key lock is built in. A mod that locks things its own way registers its rule once, at init:

```java
PandoricalApi.workRights().register(new WorkRightsApi.Rights() {
	@Override
	public boolean refusesOpening(ServerLevel level, @Nullable UUID owner, BlockPos pos, BlockState state, @Nullable BlockEntity blockEntity) {
		return MyLocks.get(level).lockedAgainst(pos, owner);   // owner null: a worker nobody owns
	}
});
```

Every registered rule must allow. chest-utils, moredoor and Kragle register theirs.

A click goes to the runner too. When a player right-clicks the body, hand it over: `runner.clicked(program, player)` runs the program's first `on click` that matches what the player holds and returns true, or returns false having done nothing, and the click is the game's. `Runner.clickFor(program, held)` asks the same question without a runner, for a body that has not ticked yet. Inside a click, `clicker` names that player (`take <item> from clicker`, `give <item> to clicker`, `if clicker holding <item>`, `trade <item> for [count] <item>`) `ask` puts a question on the [dialog screen](#dialogs), and `show` opens a [screen file](#screen-files), its choices naming its buttons. Where a mod provides a [trade screen](#trades), `give` shows its item there as a gift to accept and `trade` as a trade the player pays into, the routine waiting on it as on an ask; refused or walked away from, the worker keeps what it offered and the run fails. Without one, `give` hands it straight over and `trade` takes the price from the player's hand. Copper Golem Workers hands over a plain click, npcd any click its `INTERACT` listeners leave.

A goat horn needs nothing from the body (new in 15.58). A runner whose program has an `on horn` listens from the tick it takes that program up, and `Horns` hands it any horn blown within the instrument's own range, where the body's chunk ticks. Every other worker in earshot is never looked at. It answers as a click does, `clicker` the player who blew it, except that they may be hundreds of blocks off, and that a horn heard while it answers somebody or is on a voyage is dropped. A body that takes a program away calls `runner.quit()`, or it goes on listening. Another trigger of this kind is a record under `Step.On`, a line in `Program.step` and a way to reach `Runner.answer`; the parser, the printer and the runner treat every `On` alike.

`sail to <place>` is carried out by whatever mod has ships (new in 15.57). It provides the voyages once, at init, and Pandorical knows nothing else of them:

```java
PandoricalApi.sailing().provide((worker, to, passenger, fare) -> Ferry.setOut(worker, to, passenger, fare));
```

The step waits on the `SailingApi.Voyage` returned: arrived, it goes on; failed, the run fails with the voyage's reason. What the worker last took from the clicker, if it still holds it, goes to the provider as the fare, to be put in the worker's hand on arrival or given back to the passenger. Whoever called her with a horn is the passenger only if the provider's `aboard(worker, player)` says they already are (new in 15.58; false unless overridden); otherwise the passenger is null, and anything they paid stays in the worker's hand, or goes back to them if she fails. A voyage sails on while something else has the body (`runner.stop()`); a body that takes a program away for good calls `runner.quit()`, which ends the voyage too. With no provider the step fails, saying so.

## Dialogs

A conversation's screen: a speaker, what they say, an item and what it is for, and the answers as buttons, four showing and the rest scrolling. Village Quests' villagers, NPCs, a program's `ask` and PvP Dimensions' demo guides all use it, so every conversation in the suite looks and works the same.

```java
PandoricalApi.dialogs().open(player, new DialogApi.Dialog("Tess (toolsmith)", "Bring me three iron and I'll mend it.",
    new DialogApi.Hint("minecraft:iron_ingot", 3, "» Bring: 3x Iron Ingot"),
    new DialogApi.Choice("Hand it over", "#5CC85C", null), new DialogApi.Icon("minecraft:iron_ingot", 3), // pinned, above the rest
    List.of(DialogApi.Choice.of("Not now"))),
    (who, index) -> {
        if (index == DialogApi.WALKED_AWAY) return;   // closed, or another dialog took its place
        if (index == 0) mend(who);                    // the pinned answer is 0; the choices follow it
    });
```

The answer comes once, on the server thread, after the screen is closed, so it may open the next dialog. Opening one over another tells the old one `WALKED_AWAY` after the new one is open, and `isOpen(player)` says whether one is: an opener that clears its state on walking away checks it first, or it clears the state the next exchange just set. A player without Pandorical's client gets the text and answers in chat, and `WALKED_AWAY`.

## Settings

Per-player settings a server mod would otherwise put behind a command, on the mod's own page of
the mod menu. A mod declares its settings once at init, under its own name; `/pandorical settings`
reaches the same values as text on a vanilla client.

```java
PandoricalApi.settings().group("block-tip", "Block Tip")
    .choice("mode", "Show tips", options, "always")
    .describe("Names what you are looking at")
    .backedBy(player -> ..., (player, value) -> ...);
```

Kinds of setting:

| Kind | Declared with | Value |
|---|---|---|
| **toggle** | `toggle(key, label, fallback)` | `Boolean` |
| **choice** among named options | `choice(key, label, options, fallback)`, optionally with a picture per option | `String` (the option's id) |
| **number** | `number(key, label, min, max, step, fallback)` | `Integer` |
| **decimal** | `decimal(key, label, min, max, step, fallback)`: shown with the step's decimal places, typed values snapped to the step | `Double` |
| **text** | `text(key, label, maxLength, fallback)` | `String` |
| **colour** | `color(key, label, alpha, fallback)`: a swatch and a hex field; with `alpha` false always opaque | `Integer` (ARGB) |
| **list** the player edits | `strings(key, label, maxLength, fallback)`: entries added, edited and removed | `List<String>` |
| **list** the player prunes | `list(key, label, entries, remove)`: for what a mod collects by command or by play | `String` |

Numbers, decimals, text and colours are typed into fields on the page, and stored as they are
typed when they will do. Each setting is read with `get(player)` and written with `set(player,
value)`, and takes `onChange` listeners. Values are kept per player by Pandorical, on the
overworld, unless the mod already keeps them, in which case `backedBy` makes the screen another
way to reach the mod's own store and the two can never disagree. A change from the screen
re-labels the control in place, and lays the page out again only when a setting may have
appeared or gone.

What else a setting can say about itself:

- `check(value -> problem)`: refuse a value a player gives, from the page, the command or a form.
  Return why, said to the player as it stands, or null to take it. A list's check sees the whole
  list, so it can refuse a duplicate. `set` from code is not checked.
- `enabledWhen(...)`: shown, but unchangeable until the condition holds, for a setting that means
  nothing until another is set. `shownWhen` hides it instead.
- `requiresRestart()`: the page says the change waits for a restart, and so does the change.
- `fallback()` and `reset(player)`: every setting with a default gets a reset button beside its
  control while it differs, and each section of a page gets **Reset all**.

A page can be arranged:

- `section(title, description, collapsed)` puts a heading before the settings declared after it
  on the same `group(...)` handle, until the next section. Each `group(...)` call starts outside any
  section, and what is declared outside one goes above the page's first heading, so one part of a
  mod declaring a section never captures what another part declares on the same page. A collapsed one starts folded, and each player opens it for themselves.
- `note(text)` puts a paragraph between the settings declared before and after it.

From the command, `/pandorical settings <mod> <key> <value>` takes every kind: a colour as
`#RRGGBB`, a list as `add <entry>`, `remove <entry>`, `clear` or the whole list separated by
commas. `/pandorical settings reset <mod> [key]` puts one setting, or all of a mod's, back.

A client-side mod, with no server half to declare anything, declares from the client instead:
`PandoricalClientApi.settings().group(...)` takes the same kinds, sections and notes, each kind
as a getter and a setter over whatever the mod already keeps. What `check`, `restart`,
`enabledWhen` and `defaultsTo` say applies to the setting declared just before them:

```java
PandoricalClientApi.settings().group("my-mod", "My Mod")
    .section("Bars")
    .decimal("height", "Bar height", "In pixels", 1, 4, 0.5, () -> config.height, v -> config.height = v)
    .defaultsTo(2.0)
    .check((Double v) -> v == 3.5 ? "3.5 draws blurry" : null)
    .color("tint", "Bar colour", "", false, () -> config.tint, v -> config.tint = v)
    .defaultsTo(0xFFE0E0E0);
```

Those settings show on the title screen too: the mods list there gives a mod with any a
**Settings** button, drawn by the client with no server involved. On a server, the client tells
it what it has after the hello, the mod appears in the same menu marked *this client*, and a
change made there is handed back to the client to apply, where its check runs; a refused value
is said under the setting. `changed()` tells the server the values moved some other way. A
setting given no `defaultsTo` has no reset, since whatever it held when declared need not be its
default. A server takes up to 256 of a client mod's settings and 64 of its headings and notes,
each setting under the heading it was declared under. A page with so many headings open that it
would be too big to send folds the ones the player opened longest ago, keeping the one just opened.

### Config files

A mod whose settings are a config file can hand Pandorical the class and let it keep both:

```java
public final class MyConfig {
    @Section("Bars")
    @Entry(description = "In pixels")
    @Range(min = 1, max = 4, step = 0.5)
    public double height = 2;

    @Color
    public int tint = 0xFFE0E0E0;

    public Mode mode = Mode.ALWAYS;      // an enum is a choice; @Label names a constant

    @Text(maxLength = 32)
    public List<String> hidden = new ArrayList<>();

    @Restart
    public boolean fancy = true;
}

ConfigFile<MyConfig> config = PandoricalClientApi.config("my-mod", "My Mod", MyConfig.class);
config.get().height;                     // the live values
```

`PandoricalApi.config(...)` does the same for a server config, as server settings for ops. The
file is `config/<modId>.json`; every field that is not static or transient is a setting, in the
order declared, its label made from its name unless `@Entry` gives one, and its default the value
a new instance holds. Fields are `boolean`, `int` (with `@Color`, a colour), `double`, `float`,
`String`, an enum or `List<String>`; anything else is refused at init, naming the field. A file
that will not parse is set aside beside itself and the defaults used. The JSON is the fields by
name, so a file Cloth Config's AutoConfig wrote with its Gson serializer reads as it is; see
[MIGRATING-FROM-CLOTH.md](MIGRATING-FROM-CLOTH.md).

The file holds only the fields that differ from their defaults, so a field nobody changed follows
the mod's default when a new version changes it. Files written by a Pandorical older than that hold
every field, each at the default of its day; to carry those servers over to a new default, name the
old ones on the field, as JSON text, and a file holding one reads as the new default:

```java
@Entry(label = "Blocks at level I", was = "8")
public int blocksAtFirstLevel = 4;
```

`serverGroup` declares a mod's **server settings**: one value for everyone, shown to ops alone
under their own heading on the mod's page, and refused to anyone else from the command too. They
are for what a mod would otherwise keep in a config file - rates, cooldowns, world-shaping
switches - and `backedBy` points each at the mod's own config with a setter that writes the file,
so the file stays the record. Unbacked ones are kept by Pandorical on the overworld, and
`get(server)` reads one with no player to read it through (chunk generation, an empty server);
a backed or per-player setting throws there, since only a player can answer it.

A setting can say when it is shown: `shownWith("village-mail")` only while that mod is
installed, `shownWhen(other, value)` only while a setting declared before it has that value, or
`shownWhen(player -> ...)` for anything else. A setting not shown is not counted, not listed, and
refused from the command, and the page is laid out again when a change may have shown or hidden
one.

## Traps in structures, tints and renderers

`structures`, `blockShapes`, `blockMaterials`, `playerInventory`, `blockTints` and built-in entity
renderers work the same way, through `PandoricalApi`; read the javadoc on `StructureApi`,
`BlockCellsApi`, `BlockShapeApi`, `BlockMaterialApi`, `PlayerInventoryApi`, `BlockTintApi` and
`PandoricalApi#registerEntityRenderer` before wiring them up. Each carries a trap that nothing reports:

- **Structure ids are unique server-wide**, and a structure not despawned leaks its state.
- **Structures, block shapes and block cells are kept in memory only.** A server that stops forgets them, and
  nothing brings them back on its own. Rebuild a structure from `ServerEntityEvents.ENTITY_LOAD`
  on its anchor (which also fires the first time the anchor is added) and despawn it from
  `ENTITY_UNLOAD`; set a block's shape from whatever loads with it, and clear it when the block
  goes, or a client collides with the old shape over whatever is built there next.
- **A spawn starts a structure at full size.** `setScale` again after every spawn, including the
  one that rebuilds it as its anchor loads. A scaled structure is drawn scaled and nothing else:
  walking on it, using it and keeping it dry all take it at full size, so leave it neither walkable
  nor dry.
- **A build that stands still belongs in the land, not on an anchor.** `blockCells().setCells(level,
  pos, drawings)` (since 15.63.0) draws builds cut into cells inside one block of your mod's as part
  of the chunk's own mesh, so a crowd of them costs no entity, no tick and no draw each; hundreds in
  view as structures cost most of a frame. The block's render shape has to be `MODEL`, with an empty
  model if the build is all there is to see. Set them as the block loads and clear them as it goes,
  like a shape. Each change builds that part of the chunk again on every client that has it, so keep
  one that changes every few ticks a structure, and show a player without the `block_cells`
  capability (`blockCells().draws(player)`) a structure or displays instead.
- **A block shape has to be answered by the server block too**, or the player rubber-bands: give
  the block `dynamicShape()` so its shape is not cached by state, answer `getShape` and
  `getCollisionShape` with the shape you set, and answer a player without the `block_shapes`
  capability with a plain block, which is what their client takes it for. The client answers from
  one mixin on a block state's shape and collision, which costs a single flag check while no shape
  is set anywhere.
- **A block material covers only what the client plays itself.** `blockMaterials().setMaterial(level,
  pos, state)` makes a client with `block_materials` sound and crumble that position as `state`: its
  own player's steps and hard landings, the hits and cracks while anyone mines it (the server's mining
  events name only the position), and the break, the breaker's own included. A sound the server
  plays is already a sound when it arrives, so steps and landings of everyone else, landing dust, and
  the placer's sound are yours to play from the server. Kept in memory only, like a shape: set it as
  the block loads and clear it when the block goes. The client holds a material until the server
  clears it, which is what lets the breaker's own break, played before the server hears of it, still
  find it; a material left behind sounds over whatever is built there next. New in 15.30.
- **A block of a structure can be drawn as a build instead of itself**, such as a miniature aboard
  a ship drawn as its little build rather than its stand-in block. A `BlockEntry` carries an
  optional `CellsDrawing`: `n` to a side, a `height`, a palette of block states and one byte per
  cell indexing it from 1 (0 for air, x fastest, then z, then y: the `pandorical:cells` item
  layout), plus a `lift` in blocks (a top slab's half) and quarter `turns` clockwise. A client
  with `structure_cells` draws the build at 1/n inside that block, turned and scaled with the
  structure and lit where the block is; every other client draws the block. Only the drawing
  changes: walking on it, using it and keeping it dry still take the block. The mod that owns the
  block answers for it, so the mod building the structure needs to know nothing about it:

  ```java
  // The block's mod, at init: its saved block entity data says what it draws as.
  PandoricalApi.structures().drawings().register((state, data) ->
      state.is(MY_BLOCK) && data != null ? MyBuild.read(data) : Optional.empty());

  // The structure's mod, for each block it carries: the entry comes with any drawing attached.
  BlockEntry entry = PandoricalApi.structures().drawings().entry(pos, state, savedNbt);
  ```

  Providers are asked once per entry made, on the server; the client culls and turns a drawing
  once as it arrives. A drawing goes with its block: an entry passed again in `updateBlocks`'s
  `added` replaces it (or clears it, passed without one), a block in `changed` keeps it, and a
  removed block takes it along. So a drawing that changes is sent again as that one entry. New in
  15.31.
  A drawing's optional `textureSpan` (the seventh argument; the six-argument constructor leaves it
  at 1) cuts one copy of each texture across that many of its cells to a side, as `setTextureSpan`
  does for a whole structure: a build at `textureSpan = n` reads as one block carved to its shape,
  as a full-scale miniature does aboard a ship. It goes on its own channel, so a client too old to
  read it draws the cells with their own textures. New after 15.49.0.
- **A structure's signs keep their words.** `drawings().entry` takes them from the saved block
  entity data along with any drawing, and the client draws them with the game's own sign renderer,
  dye, glow and both sides. They go with the block as a drawing does: a block in `changed` keeps
  them, so words that change are sent again as that one entry. A client too old for the channel
  draws the board blank. New after 15.61.0.
- **Anything drawn on a moving structure blends by the structure's own rule**
  (`StructureInterpolationHandler`, over `StructureManager.INTERPOLATION_TICKS`). A vanilla blend
  sits a different distance behind the server, and the gap is what a rider sees. Server-only
  entity stubs and cushions already do; push their position every tick (cushions need
  `needsSync`, since vanilla never expects one to move).
- **A structure is drawn from one mesh, baked again whenever its blocks change.** A client draws
  each structure on screen as a single baked mesh moved by its pose, so a 2,000-block ship costs
  a draw per layer a frame rather than 2,000 block models. Every `updateBlocks`, and every drawing
  sent, bakes the whole mesh again on every client that sees it: send a change when the block
  changes, never every tick to hold it where it is (a furnace's lit state, say, is sent when it
  flips). The mesh is baked with the structure's own blocks as neighbours, so faces between them
  are culled, ambient occlusion shades their corners and context models join across them, as the
  same build does standing in the world. Light is read in the open cell each block shows a face
  to, and tints, a biome's or a `positional` paint, at the world position each block stands at,
  as the block is baked. The light a structure carries is held steady: within reach of its own
  glowing blocks, block light no brighter than they could give is taken as theirs, falling off a
  level a block in the structure's own grid, so light blocks a mod moves along with a ship (as
  big-boats does) do not bake it again as it sails, and a lantern aboard hides outside light
  dimmer than its own beside it. Light from outside bakes the mesh again: two levels changed
  somewhere, at most twice a second (a lit harbour going by, a torch carried across the deck);
  one level, at most every five seconds, so until then the light there may be a level off.
  Pandorical's dynamic lights count as outside light. Translucent quads are put among the frame's
  other translucent things by the middle of the structure's, and sorted back to front among
  themselves, every frame. A structure draws block models only: a block entity's
  renderer (a chest lid, a sign's text) was never drawn on one and still is not. Start a client
  with `-Dpandorical.skip=structuremeshes` to draw every block every frame instead, as before
  meshes, for a picture of each to compare; LambDynamicLights being installed does the same.
- **Tints are registered before the client asks.**
- **A tint only reaches faces with a `tintindex`**, and most vanilla models carry none.
- **A tint multiplies**, so over a coloured texture half the palette disappears. Drain the texture
  to grey and give `positional(fallbackArgb, ...)` the colour every unpainted position keeps.
  Particles a painted block throws from its animate tick wear the paint too, brightness kept.
- **Painting a vanilla block needs a model override that adds a `tintindex`**, shipped through
  `ContentApi#registerAsset` under the `minecraft` namespace; the synced pack sits at
  `Pack.Position.TOP`, so it wins over vanilla's copy. Without it the colours arrive, land
  nowhere, and the block stays exactly as it was.

`playerInventory` covers more than slots, and the rest is easy to miss looking for it:
`registerButton` puts a square glyph button on the vanilla inventory panel, `onButton`
answers a press, and `setButtonGlyph` changes what one player sees on one button - which
is how a button that is a switch says which way it is set. `nameButton` gives a button the
words a glyph cannot: the tooltip under the pointer, and what the narrator reads when Tab lands
on it (each one is a focusable widget on the panel, pressed with Enter or Space as a click
presses it). `setButtonName` changes them for one player, as a switch's glyph does. A button
with no name is read by its glyph, or by its id when the glyph is an item. `registeredSlots` walks every
slot group, for the mods that have to empty the whole extra inventory rather than one
slot they already know the name of. A slot written on respawn must be written from an
`AFTER_RESPAWN` listener in a phase after `PlayerInventoryApi.RESPAWN_PHASE`: Fabric carries the
extra slots across from the default phase, and anything written before that is overwritten with
the dead player's copy.

## Ambience

Richer ambience, a client setting, layers vanilla's own sounds by where the player is. What it
plays is data: each strand is `assets/<namespace>/ambience/<name>.json` in any resource pack or
mod, read again on every resource reload (F3+T). A mod gives its dimension or biomes a sound of
their own by shipping strands; a pack retunes one of Pandorical's by the same path
(`assets/pandorical/ambience/birds.json`), or silences it with `"amount": "0"`.

```json
{
  "family": "day",
  "kind": "call",
  "sound": "minecraft:entity.parrot.ambient",
  "volume": 0.18,
  "pitch": [1.4, 1.9],
  "amount": "outside * daylight * biome(\"#c:is_forest\") * (dawn ? 14 : 5)",
  "muffled": true
}
```

- `kind`: a `bed` loops beneath everything, and `amount` is its share of `volume`, faded toward;
  a `call` plays now and then from around the player, and `amount` is how many times a minute; a
  `beat` plays that many times a minute evenly, like a heartbeat; a `step` sounds on footsteps, a
  `jump` on leaving the ground, a `land` on coming back to it and a `swing` on the player's attack
  at the air or a creature, and `amount` is the chance each
  has. These follow the player, on vanilla's own footfalls, or with `"who": "others"` the players
  and mobs nearby, and while they are asked `self`, `sprinting`, `sneaking`, `armor` (the share of
  armor slots filled), `brushing` (legs passing through a plant), `rained_on`, `fall` (blocks
  dropped, for a landing), `holding` and `wearing` are the walker's. Their `sound` may be borrowed:
  `"worn"`, one of the walker's armor pieces' own equip sound; `"brushed"`, the plant they pass
  through, by its hit sound; `"ground"`, the block underfoot, by its step sound or its fall sound
  for a landing. So a mod's armor, plants and blocks sound as their makers meant.
- `family`: `wind`, `water`, `day`, `night`, `underground`, `strange`, `village`, `gear` or `others`, each a toggle
  the player has; anything else falls under "Added by mods and packs".
- `pitch`: one number, or a range picked from each time. `muffled`: a call heard from indoors
  comes in quieter. `"from": "bell"`: a call rings from the nearest bell; `"from": "self"`: at the
  player's hand, turning with them; `"from": "portal"`: from the nearest nether portal, a bed
  there too, its amount asked of what lies past it. Past it is the far side the server shows when
  it has immersive portals, its world, biome and blocks; otherwise vanilla's guess, the nether past
  an overworld portal and the overworld past a nether one. `portal` (how near, 1 within two blocks
  and 0 at sixteen) and `weeping` (the share of the frame that is crying obsidian) are the near
  portal's, so a festering portal can be heard to weep.
- `amount` is arithmetic over the surroundings: `+ - * /`, comparisons, `&& || !` (true is 1),
  `a ? b : c`, `clamp(x)`, `clamp(x, lo, hi)`, `min`, `max`, `abs`, and `biome("#tag" or "id")`,
  `block("#tag" or "id")`, `dimension("id")`, `holding("#tag" or "id")`, `wearing("#tag" or "id")`
  and `rain_on("#tag" or "id")`, the share of the open-topped columns around with that on top;
  `near("#tag" or "id")`, how near the nearest such block is (1 beside it, 0 at 32 blocks; any
  block within twelve across, a block entity such as a spawner or suspicious sand much further);
  `entity("#tag" or "id")`, the same for a creature this client can see, out to 64; `count("#tag" or
  "id")`, how many such creatures are awake within 32 blocks (a sleeping villager isn't counted, so a
  village quietens as it goes to bed); `structure("id"
  or "#tag")`, 1 inside such a structure (the server says which, so only with Pandorical there);
  `place("sea" | "stream" | "lake" | "lava")`, how near the nearest open water or lava of that kind
  is, out to 48 blocks (the surface, or lava underground); `opening`, indoors or in a cave how near
  the nearest way out to the sky is, 0 outdoors;
  `approach("id" or "#tag")`, how near such a structure is from 96 blocks off (1 at its edge, also
  from the server); `framed("id" or "#tag")`, how near an item frame holding that item is, out to 16;
  `near("minecraft:blast_furnace[lit]")` asks only for a lit one;
  `standing_on("#tag" or "id")`, the block under the player's feet; `vehicle("#tag" or "id")`, the
  entity type they ride; and `value("mod:name")`, a number the server sent with
  `PandoricalApi.setAmbience(player, "mod:name", value)`, 0 until it does. A server mod can so
  drive a sound by its own state (how corrupted the land is, how near something is) and ship the
  strand that listens in its own `assets/<mod>/ambience/`, which Pandorical sends its clients. The names, most of them 0 to 1: `overworld nether
  end submerged open underground indoors outdoors outside cavern altitude daylight night dawn dusk
  full_moon rain snow thunder storm_coming after_rain gust insects eyeblossoms_open creaking_active
  temperature forest jungle taiga swamp grassland savanna desert badlands snowy beach ocean river
  peaks pale_garden mushroom deep_dark lush_caves dripstone_caves leaves water lava ice flowers
  crops bell health dripping self sprinting sneaking armor brushing rained_on fall waterfall air portal weeping riding speed blocking soft raid dreaming hush` (`hush` from 0 to 1 near a sculk shrieker, in an ancient city, or as a server mod sends `pandorical:hush`; `speed` in blocks a second, the mount's when riding; `soft` the share of wool, carpet, beds, books and hay near; `raid` while a raid's bar shows; `dreaming` in one of Pandorical's dreams). A strand naming anything else is left out when it loads, and the log says why.
- `/ambience` prints what the player is in and each strand's share; "Show what's playing" in the
  setting keeps that on screen while tuning.

### Shaping and layering

A strand can make a sound vanilla doesn't have from the ones it does. `"pitch"` reaches from 0.1 to
6, past vanilla's half to double. `"start"` (seconds, or a range) begins partway in, and `"length"`
cuts it short, so a sliver of a chime becomes a chirp. `"attack"` and `"release"` swell it in and
fade it out over seconds. `"treble"` and `"bass"` keep a share of each (0 to 1). `"offset"` stands it
aside and `"motion"` moves it, in blocks and blocks a second. `"layers"` plays several sounds
together, each with its own `sound`, `volume`, `pitch` and `delay` and inheriting the strand's
shaping unless it sets its own. `"pattern"` plays the whole voice again at each step, with its own
`delay`, `pitch`, `volume` and `offset`: three rising steps make a phrase. A burst of voices is
capped, so a pattern can't take every channel the game has. Treble and bass need OpenAL's effects,
which nearly every system has; without them a sound plays unfiltered.

Anything that implies life, a bird or an owl, stays faint and far back: muffled, low, rare.

### Where a strand sounds from

`"from"` is `"around"` (the default: a spot six to sixteen blocks off), `"self"` (at the player's
hand), `"bell"`, `"portal"` (from the far side's sounds), or one that needs `"at"`: `"near"` a block,
`"entity"` a creature, `"framed"` an item in a frame, `"place"` a kind of open water or lava, each
sounding from the very thing and silent without one. `"outside"` is around the player outdoors, and
indoors or in a cave from the nearest way out: the wind at the window, crickets through the door.

### Zones and server rules

A server can play, mute and hush strands for a player by sending values named
`<source>|play:<strand id>`, `<source>|mute:<strand id>` and `<source>|hush` with
`PandoricalApi.setAmbience`, the source being the mod's own name (`pvp-dimensions|mute:pandorical:birds`).
A client takes the strongest of each across sources: a played bed sounds full and a played call
comes six times a minute, though one sounding from something still needs the something there; a
mute silences it; the hush quiets nature as `pandorical:hush` does. Operators draw boxes that do this
with `/pandorical ambience zone add <name> <from> <to>`, then `play`, `mute`, `hush`, `mood`, `clear`,
`remove` and `list`; players inside are also sent `zone:<name>`. What a zone plays or mutes itself
wins over its mood.

A **mood** names a set of those rules, so mods agree on what "tense" sounds like. Moods are data,
`data/<namespace>/ambience_mood/<name>.json` in a mod or datapack:

```json
{ "label": "Tense", "hush": 0.7, "play": ["pandorical:wind_howl_low"], "mute": ["pandorical:birds", "pandorical:owl"] }
```

Pandorical ships `calm` (nothing changed), `tense` (nature hushed under a low howling wind),
`stormy` (the wind howls high and gusts sweep past; the birds stop) and `silent` (nature taken
away). The server expands a mood into the values above; clients need nothing new.

- `PandoricalApi.setMood(player, "mymod", "tense")` sends it under the source `mymod`, taking back
  that source's last mood; `null` takes it away. A bare name is Pandorical's, `"mymod:eerie"` a mod's
  own. False for a mood no datapack defines.
- `PandoricalApi.moods()`, every mood by id with its `label`, `hush`, `play` and `mute`
  (`AmbienceMood`), for a screen that offers them.
- `PandoricalApi.moodValues("mymod", "tense")`, the values it would send, for a mod that keeps its
  own record of what each player was told.
- `/pandorical ambience zone mood <name> <mood>` sets a zone's.

Moods are kept to sounds that claim nothing untrue: stormy howls but plays no thunder, which would
say a storm is there.

### Far-off sounds

`PandoricalApi.playFar(level, at, sound, loudness, from, reach)` lets players between `from` and
`reach` blocks of a real sound hear it, late and dull from its direction. Pandorical does this itself
for explosions (out to 64 blocks plus 48 for each block of blast radius) and raid horns (to 256).

It also warns of real danger this way, and only while the creature is there: a warden between 16 and
96 blocks off is felt as a faint, low heartbeat through the stone every two seconds; a living wither
within 160 blocks moans now and then; and in the End the dragon's growl carries across the island
past the 80 blocks its own reaches. Each player is looked around for every two seconds among the
entities already loaded, so nothing is loaded to find one.

### Naming a world

`WorldNames.of(dimension)` is a world's name as it reads mid-sentence, a `Component` resolved in
the player's own language: "the Nether", "the geode". `WorldNames.plain(dimension)` is the same as a
string in the server's language, for text built as a string. The name is `dimension.<namespace>.<path>`
in the lang file of the mod that adds the world, written with its "the"; the game's three are named
by Pandorical. A world nobody named reads as "the" and its id in words, so a sentence never says
"the the_nether". Write "in " + the name, never "in the " + it.

### Structure motifs

The first time a player enters a kind of structure in a world, it plays
`composed/motif/<structure path>.json` in the structure's namespace, or a family's: `village_plains`
falls back to `motif/village`, `ocean_ruin_cold` to `motif/ocean_ruin`. A mod gives its own
structures a few notes of their own this way; without one it is a plain chime.

### Composed sounds

`assets/<namespace>/composed/<name>.json` makes a sound the game has no file for, written as a strand
is (`sound`, `volume`, `pitch`, the shaping fields, `layers`, `pattern`, `subtitle`) but with no
`kind` or `amount`. Whenever anything asks the game for the sound `<namespace>:<name>`, a server's
`level.playSound` with `SoundEvent.createVariableRangeEvent(id)` included, a Pandorical client plays
it as composed, at the place, volume and pitch asked for, in the category asked for. It plays once:
a looping sound asked for by a composed id plays its first pass. A client without Pandorical hears
nothing, as for any sound it has no file for. A mod's creature gets a voice of its own this way,
never one borrowed from another creature.

### Shaped sounds from the server

`PandoricalApi.playShaped(level, at, sound, range)` plays a `ShapedSound` at a spot to every player
in the level within `range` blocks (up to 256), and `playShapedTo(player, at, sound, range)` to one.
A `ShapedSound` is any sound event shaped as a strand's layer is: `volume`, `pitch` from 0.1 to 6,
`treble` and `bass`, `start` and `length` in seconds, `attack` and `release`, `motion` in blocks a
second or an `orbit` round the spot, and up to eight `layers`, each its own sound with a share of
the volume and pitch and a delay in ticks.

```java
ShapedSound chirp = ShapedSound.of(Identifier.withDefaultNamespace("block.amethyst_block.chime"))
    .pitch(3.0F).start(0.05F).length(0.15F).treble(0.6F);
PandoricalApi.playShaped(level, Vec3.atCenterOf(pos), chirp, 48);
```

A Pandorical client plays it as the ambience plays its voices, whether or not the richer ambience is
on, fading to nothing at `range`. Any other client is sent the sound and each layer as a plain
sound, its pitch held to vanilla's half to double, its volume raised past one to carry as far as
`range` the way a jukebox's song does (`ShapedSound.vanillaPitch`, `vanillaVolume`). Both are in the
records category, so the Jukebox/Note Blocks slider governs them: this is for music a player made,
which may borrow any sound because the player chose it, and not for a sound that claims something is
there. New after 15.46.0.

One played with `playShapedTo` is known by the client to be for that player alone, which is what a
screen built with `hushOtherSounds()` lets through (see "Hushing everything else"): play a screen's
previews that way. New after 15.49.0.

### Sounds that mean something

Many of the game's sounds tell the player something is there: a zombie's groan, a sculk sensor's
click, the warden's heartbeat, a nether portal's hum, a dripleaf tilting under a foot. A strand uses
such a sound only where its source really is (`"from": "framed"` sounds from the nearest item frame
holding the item named in `at`): `"from": "entity"` with `"at": "minecraft:fox"` calls
from the nearest fox this client can see (further off than vanilla carries it), and `"from": "near"`
with `"at": "minecraft:pointed_dripstone"` drips from real dripstone. Anywhere else, use a texture
that claims nothing: wind, water, wood and stone knocks, metal, sand, gravel.

### Subtitles, loudness and hushing

A strand's sounds show no subtitle unless it gives one, `"subtitle": "Birdsong"` (words or a
translation key): the borrowed sound's own would say a parrot talked. `"loudness"` scales each
sound a call, beat or step makes by a formula from 0 to 1, so a far giant thuds quieter than a near
one. Two server values are Pandorical's own: `pandorical:hush`, from 0 to 1, quiets the birds,
insects, frogs, bell and the murmur of villagers (a village that shuns the player goes still around them), and
`pandorical:dreaming`, which Pandorical sends itself. Players set each strand's volume by ear with
`/ambience tune`.

### What armor sounds like in steps

A `"sound": "worn"` strand borrows each piece's equip sound. An armor that shares its equip sound
with another (most borrow diamond's) can be told apart in steps without changing how it sounds
going on: `assets/<namespace>/ambience_worn/<any>.json` maps item ids or `#tags` to a sound.

```json
{ "quartz-armor-justfatlard:quartz_helmet": "minecraft:block.calcite.step" }
```

## For client-side mods

A mod with no server half reaches Pandorical from the client. What the suite's client mods use:

- `PandoricalClientApi.settings()`: a page in the mod menu, see Settings.
- `PandoricalClientApi.config(...)`: a config file shown as that page, see Config files.
- `NavigableScreen`: where a Pandorical screen's interactive parts are, for a navigator.
- `PandoricalContainerScreen#getRecipeStation()`: what a crafting screen crafts, for a recipe book.
- `InputHints`: whether the hands in use are a pad or a keyboard, which hint lines read.
- `KeybindManager.poolMapping(slot)`: a pooled keybind to drive from another input.

Only `client.api` is kept stable; the rest are classes a client mod can reach, and may move.

## Checking a build

`./gradlew build` compiles, which proves nothing about mixins: they bind at launch.
`xvfb-run -a -s "-screen 0 1280x720x24" ./gradlew runClientGameTest` launches a client
off-screen, applies every mixin, joins a world, and fails on any mixin whose target has moved.
That is the smoke level, which runs no test body; `-Ptest.level=full` runs them, screens and
clicks included.

`Smoke.run` also fails, at either level, when one of the mod's own items or blocks has no name in
its lang file (its namespace is its id, or its id without `-justfatlard`). The inventory hides a
missing name whenever a stack carries one of its own, so it shows only where the game names a thing
without its stack: Block Tip's card, the statistics screen. The same goes for its entities and
effects, and for the worlds, biomes and structures in its data: `dimension.<namespace>.<path>`,
`biome.…` and `structure.…` (a `/` in the path becomes a `.`). A world is named mid-sentence, as
"the geode", for `WorldNames` to put in a message; a structure as players call it, as "Cloud
Citadel", shown the first time someone finds one. Pandorical names the game's own structures, and
its test fails for any of those left without a name. `EveryModNamed`, among Pandorical's own
tests, checks every mod loaded, which in `mc-smoke`'s one client is the whole suite.

A name is in Title Case, as every name in the game is: "Owl Plushie", not "Owl plushie", with "of",
"the" and the like kept small inside it. `Smoke.run` and `EveryModNamed` fail a mod's item, block,
creature, effect, biome or structure name that is not; a world's name is written to stand
mid-sentence ("the geode") and is let be.

Once a world has built the game's commands, it fails too when one of the mod's commands has nothing
said of it, by the command or any of its subcommands, through `PandoricalApi.commandHelp()`: the
mod's page in the mod menu would list it with no word of what it is for. A mod that does not know
Pandorical, by any dependency, is let be, as it has nowhere to say it. `EveryModNamed` checks this
for every mod as well.

It fails, at either level, when an entry in the mod's own English lang file, a note of its changelog
or a line of its README or of a docs page it packs outside code joins with a dash: an em or en dash, or a hyphen standing between words. The suite's
text uses a colon, a comma or a full stop, and the README is in-game text too, as the mod's page
shows it. A mod run from its build folders has no README beside it, so the one in its project is
read, and its `docs/` when its build packs them. `EveryModNamed` checks every mod's. Text written into a mod's code is not checked here, as
only a reading tells a dash in a sentence from a minus in a sum: `mc-dashes` lists it to read.

A test client is told not to throttle itself when idle (`inactivityFpsLimit` is set to
`MINIMIZED` every tick whenever `pandorical.test.level` is set: every tick, because Fabric puts
every option back to its launch value before each test). Nothing types under xvfb, so ten minutes in
it would cap itself at 10 frames a second, and a client test ticks once a frame: every long run,
`mc-test`'s one client for the whole suite above all, went at half speed. `AwakeClient` checks it.

A mod whose tests need no client lists them under `"fabric-gametest"` in its
`src/gametest/resources/fabric.mod.json` instead, and `gametest.gradle` gives it
`./gradlew runGameTest`: a headless server, no xvfb, about half the time of a client run, with
the same `-Ptest.level`. Its tests are `@GameTest` methods; `ServerSmoke` in the test kit is
`Smoke`'s server half (`loaded`, `run`, `full`, and `player` for a survival player whose tick runs).
Any `"fabric-client-gametest"` entries such a mod keeps are its pictures, run only with
`-Ppictures`.
