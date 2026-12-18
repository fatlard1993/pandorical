# Pandorical

<a href="https://fatlard1993.github.io/ender-index/mod/github/fatlard1993/pandorical"><img src="https://fatlard1993.github.io/ender-index/badge.svg" alt="Get it on ender index"></a>

Install this if a server asked you to. It lets that server draw screens, overlays and blocks vanilla Minecraft has no way to show you.

![A player on open grass under a server's drawing: a corner panel with three unread, a key prompt, a ration bar in place of the hunger bar, three marked chests, and a raft floating overhead](screenshots/server-drawn.jpg)

Everything above the grass in that shot comes from the server: the corner panel and the prompt, the ration bar standing where the hunger bar would be, the marked chests, and the raft floating as one piece. The client installed one mod.

Normally a modded server means every player installs every mod, matched version for version. Pandorical replaces that with one install. The server keeps its mods, you keep Pandorical. Its mods send the screens, overlays, blocks and keys; your client draws them. Add a mod to the server and you see it next time you log in, with nothing to download.

It also tidies up vanilla on its own, wherever you play: dynamic lights, faces in chat, effect timers, clearer overlays and more, each a setting of yours (**On its own, in your game**, below). And it carries switches a server can turn on for everyone, from sleep that speeds the night along to a hat of anything (**What a server can switch on**).

## What a server can show you

- **Real interfaces**, instead of everything pretending to be a chest. Quest dialogue, a mailbox, a trade window, a crafting station with its own layout.
- **HUD overlays** that sit alongside your hotbar or replace a vanilla bar outright, and update live.
- **Custom blocks and items** that arrive when you join, with no resource pack to install and no download prompt.
- **Rebindable keys** the server defines. They appear in your normal controls screen under "Pandorical", and rebind like any other key.
- **Moving structures**, like a ship built out of blocks that sails as one piece. One the server marks walkable is solid underfoot and carries you with it, so you can stand and walk on a ship's deck while it sails and turns, mobs and dropped items stand on every block of it too, climb its ladders, and use its doors and chests, for blocks the mod tags `pandorical:usable_on_structures`. One can also keep the sea out of part of itself, so a ship's hold below the waterline is air you walk and breathe, not water you swim.
- **Models a block across**: a structure drawn at a scale, so a whole build shows as a model on a shelf, and a block given a shape of its own where it stands, so the model is stood on, walked under and aimed at exactly where it is solid, and heard and broken as what it is made of. Carried as an item, the model shows its own build in your inventory and your hand. Carried aboard a moving structure, such as a ship at sea, it shows its build there too.
- **Pointing at things**: press **Z** (or type `/point`) and whatever you are looking at, a block or a mob, is outlined for everyone nearby in your colour for a few seconds, with a line from you to it. Your colour is your team's, or the colour your name is shown in. Players without Pandorical see it too, and use `/point`.
- **Camera control**, when a server wants to pull the view back.
- **Cosmetic overlays** on particular mobs or chests, so you can tell one from another.
- **Mobs in a different shape**: a server's mod can redraw a mob with its own model, or with its own parts resized and moved, and it still walks and fights as before.
- **New mobs**, with nothing to install but Pandorical: a server's mod can add an animal of its own, and you meet it in its own skin, built on a vanilla mob the game already knows how to move.
- **One block at one place a different colour**, so two of the same block in two places can be told apart on sight.
- **Extra squares and buttons on your own inventory screen**: a slot that only takes a map, a compass slot beside it, a button that tidies your pack. They sit in the vanilla panel and behave like the rest of it.

None of that is content of Pandorical's own: no items, no blocks, no recipes, nothing added to a world. Everything above comes from a mod on the server.

![Pointing at a sheep: pink marks, the pointer's team colour, sparkle over it, with a dotted trail running to it from the player who pointed](screenshots/pointing-at-things.jpg)
![The notice tray: three notices waiting, a still-here check, a teleport request from the nether, and the village's post, each with its answers](screenshots/notices.jpg)

## Do I need it?

- **Playing on a server that uses it**: yes. A server whose mods add blocks, items or creatures turns a game without it away as it connects. One whose mods only change how things behave lets you in, and a screen or overlay you would have seen is simply not there, or a mod tells you in chat that it needs Pandorical.
- **Playing on a vanilla or unrelated server**: the handshake never happens and nothing is drawn for the server, but everything under **On its own, in your game** works as it does anywhere, and sixteen rebindable "Pandorical Action" rows wait in your controls screen until a server names them.
- **Running a server**: install it on the server too, alongside whichever mods depend on it. It is the one mod in this suite that belongs on both sides.

## On its own, in your game

These need nothing from the server. Each is on Pandorical's page of the mod menu, under your client's settings.

- **Dynamic lights** (on): a torch in hand or worn, a glowing item on the ground or in a frame, a burning or glowing mob, a blaze, glow squid, magma cube or allay, a fireball, a falling block lit like its block, and a creeper about to explode light what is around them; flames go out underwater, and how often lights move, whether mobs and your own light count, and how creepers and lit TNT glow are settings. Left to LambDynamicLights when that is installed.
- **Effect timers** (on): a bar on each status effect icon, on the HUD and in the inventory, showing how much of the effect is left; its colour is the effect's own, green, red or blue by whether the effect is good, bad or neutral, green through yellow to red by how much is left, or colours of your own, and on each screen it can be turned off, run any of four ways, sit along either edge and be made thicker, shorter or shifted; it can hide while more than so many seconds are left, and a beacon's effects get one always, never, or once you have left the beacon; none for infinite effects. On the HUD each icon also writes its time left, compact as 45, 1m or 2h, as a clock, or in seconds, with infinite effects as ∞, and its level as a numeral in the corner, in a colour of your own and with or without a shadow; either can be turned off.
- **Shield lowered** (0 for each hand, in percent: how far below its usual place a shield in that hand is held in first person, so it hides less of the view; at 100 only its rim shows above the hotbar; left to ShieldScaler or Custom Shield Scale when one is installed), and **shield hidden until raised** (off).
- **Container habits** (on): dragging with an empty hand moves every stack you cross, though a crafting, furnace or trade output only with shift held, so a stray drag does not spend a stack of ingredients. `container_habits=false` in `config/pandorical-client.properties` turns it off.
- **Culling**, so the game has less to draw. What Pandorical draws for a server is culled the way the game culls its own blocks: a structure or model out of view is not drawn, and the faces hidden between its blocks are skipped. Then three settings:
  - **Leave out what is out of sight** (on): rain and snow out of view, beacon beams out of view, sign text seen from behind its board, and a map seen from behind its frame. Nothing on screen changes.
  - **Leaf culling** (off): leaves and mangrove roots walled in on every side are not drawn, keeping a one-block shell so a canopy shows no daylight through its gaps. A mod on the server can turn it on for everyone. It works under Sodium as under the game's own renderer.
  - **Items in frames drawn within** (0, in blocks): items in item frames further away are not drawn, which spares a wall of them; 0 draws them at any distance.
- **Load guard** (on, Windows only): for the first three minutes after launch and the first ninety seconds of each join it keeps the JVM's own log and samples its threads, which stopped a native crash some Windows players hit while loading. It is kept in `config/pandorical/load-guard.properties` as `enabled`.

Faces in chat puts each sender's face beside their chat message, and needs nothing from the server. By default the face goes just before the sender's name, wherever the server's chat format puts it; it can go at the start of the line instead, with other lines moved over to match. When the server says who sent a message, that player's face is used. When it does not, as with many chat plugins and Discord bridges, the sender is worked out from the online players' names, tab list names and nicknames in the message. Finding the sender can be limited to the server's word only or to the text only, and nicknames can be added by hand or learned from EssentialsX's `/realname`. Online players' faces also show in the command suggestions list. The space after the face, a shadow and a slightly raised hat layer are settings too, under **Faces in chat** on Pandorical's client settings. A server can turn faces off with a resource pack carrying the same opt-out file Chat Heads reads, `assets/chat_heads/disable`.

Screen overlays, each starting as the game draws it, change what is laid over your view:

- The flames while you burn can sit lower (0 to 100 percent), be fainter (90), or go entirely when fire cannot hurt you, with fire resistance or in creative (off).
- The underwater texture can go (on).
- The inside of a block your head is in can be brighter (10).
- Anything worn on your head can lay a colour or a texture of your choosing over your view, written as item -> #AARRGGBB or item -> a texture such as minecraft:misc/pumpkinblur, and stained glass tints it its own colour and tinted glass darkens it to start with.
- A carved pumpkin or anything else worn over your face, the spyglass and its surround, the frost of powdered snow and a nether portal's swirl can each be faded (100 percent each), and the spyglass surround given a colour of your own (black).
- The elder guardian's face when it curses you can be fainter and smaller (100 percent each).
- The shade over a hotbar item on cooldown takes a colour of your own.
- Your hand can stay in view when F1 hides the HUD (off) and show while you are invisible (0 percent, as vanilla shows none).
- A totem of undying's pop when it saves you, and one held in first person, can be smaller or gone (100 percent each).
- Lava (0, vanilla's, or up to 64 blocks), water (100 percent, up to 400, and clear the moment you dive in) and powdered snow (0, vanilla's 2, or up to 64 blocks) can be seen through farther, only where it is safe unless asked otherwise: lava when fire cannot hurt you, water with water breathing, conduit power or night vision, powdered snow when it cannot freeze you (on).
- Blindness and the warden's darkness can close in less, or not at all (100 percent each).

They replace Overlay Tweaks, Lava Clear View and Clear Water and Lava, which Pandorical will not load beside; the totem, sight and effect settings step aside for Small Totem Pop, Totem Tweaks, See Through Lava, Fog Begone, No Fog Perfected and Clear Vision, which do more.

Dark loading screens (off) draw the loading screen, the connecting and world-loading screens dark, in five colours of your own; Dark Loading Screen's settings are taken over the first time.

Richer ambience (off) layers vanilla's own sounds, and no new ones, by where you are, the hour and the weather: wind up high and gusting before a storm, birds in the woods and insects at night, rain pattering on the leaves and ticking on the glass around you, a waterfall rushing, drips and bats underground, a village bell from where it hangs, your armor sounding in your steps and a torch crackling in your hand, and a nether portal breathing the world past it, a frame of crying obsidian weeping.

The End hums, its void yawning deeper where no land lies beneath, with endermen murmuring far off, chorus creaking, gateways and the exit portal humming, crystals singing and the void stirring around the dragon; an end city is heard from afar and inside, its ships groaning.

Each family of sounds can be turned off, and a readout shows what is playing. With it on, thunder arrives late by the strike's distance and quieter the further off (on), and every sound in the world rings in the room you hear it from and comes through walls and water muffled (on, through OpenAL's effects; left to Sound Physics Remastered when that is installed). The sounds are data, so a resource pack can add its own: see `DEVELOPMENT.md`.

Music steps aside (on) fades vanilla's music back for a storm, the deep dark, a raid or a weeping portal, and wind you can see (on) blows leaves off the trees in the gusts you hear; a room lined with wool and books rings less, a dream rings long and hazy, and far sounds lose their treble to the air. `/ambience tune` sets each sound's own volume by ear. Ambience sounds show their own subtitles, or none, never the vanilla sound's they borrow.

Inventory sounds (off) tap each item with what it is made of as you pick it up, move it and take it in hand.

## What a server can switch on

Pandorical's own page has these server settings, each leaving the game as vanilla has it until an op changes it or a mod on the server asks otherwise. Immersive portals also has a client setting of your own (on), which only ever does anything on a server that has them.

- `immersivePortals` (off): a nether portal shows what is past it through the swirl and you step through in half a second instead of four, the change of world drawn as one swirl rather than a loading screen, with a squelch going in and coming out (it pairs portals too, unless an op has turned pairing off).
- `pairNetherPortals` (off): each nether portal remembers the one its first traveller came out of, both ways round, and a trip home comes out where it went in.
- `endReturn` (off): the End's exit portal puts you out beside the End portal you came in by rather than at your bed, and at your bed only if that portal is gone.
- `clumpExperience` (off): XP orbs of any value merge into one that a touch takes whole.
- `itemMergeRadius` (5, in tenths of a block, vanilla's reach, up to 160) and `itemMergeVerticalRadius` (0, level only, as vanilla): how far apart dropped stacks merge, across and above and below, never through a block. `itemsMergeOnDrop` (off) merges a stack the moment it lands rather than on its next look round. `itemsNeverMerge` lists item ids or `#tags`, of items or of the blocks they place, that never merge, and `itemsMergeFromAfar`, when not empty, lists the only ones that merge from further than vanilla. An item in the tag `#pandorical:drops_never_merge` never merges either, and one in `#pandorical:drops_merge_as_vanilla` merges only as close as vanilla's; Get It Together, Drops!'s `#getittogetherdrops:do_not_combine` and `#getittogetherdrops:ignore` count the same, so a data pack written for it still works.
- `itemTrackingRange` (0, meaning vanilla's 96 blocks): how far off players are sent dropped items and orbs; vanilla clients see only the bigger orbs.
- `sleepSpeedsNight` (off) and `sleepSpeed` (40): sleeping speeds the night up instead of skipping it, the more players asleep the faster, up to that many times with everyone asleep, the sky turning smoothly even on a vanilla client; a thunderstorm is still slept through the vanilla way. Under **Sleeping, in more detail**, folded: waiting for the `playersSleepingPercentage` gamerule before speeding up (off, so one sleeper is enough), how much a few sleepers count (0.5, in proportion to the share asleep), a countdown in the action bar (on), and what else keeps pace with the night near players: crops and plants (on), furnaces, hoppers and other block entities (off), snow settling (on), water freezing (on), lightning (on), game time and scheduled functions (off), and animals and monsters (off), each at a share of the night's pace (25 percent).
- Under **Dreams**, shown once a mod on the server adds a dream: `dreams` (off), `dreamChance` (10 percent a night) and `dreamChanceGrowth` (5 percent more for every night slept without one): a player who sleeps in the overworld may wake in a dream, their things put aside until they wake and only the dream's keepsakes coming back. Each dream added has its own switch and a weight from 0 to 100 against the others. A dreamer wakes by the wake key (U), `/wake`, a fall or a blow that would kill (alive, as they lay down), and counts as asleep, so their night passes as a sleeper's would.
- `rainGrowth` (off) and `rainGrowthTicks` (1, up to 8): a crop under open sky in the rain gets that many extra growth ticks; light and moisture still decide. What counts is the block tag `#pandorical:rain_grown`, which takes in `#useful-hoe:rain_grown`. Useful Hoe asks for it on.
- `unattendedKillXp` (off) and `unattendedKillPercent` (75): a mob that dies with no player's hand in it, to a fall, lava, a golem or a trapdoor, drops that share of the XP a player's kill would. XP Crush asks for it on.
- `wearAnything` (off): anything can be put on the head, a block, a tool, a fish, by placing it in the helmet slot of the inventory, with `/hat`, which swaps what is in your hand with what is on your head, by using it on an armour stand's head, or from a dispenser onto a bare head in front of it. On an anvil it takes a helmet's enchantments from a book, and a hat cursed with binding stays on outside creative.
  - `hatListAllows` (what may not be worn) and `hatList` (empty): the list names either what may not be worn or the only things that may, as item ids or `#tags` of items or blocks, such as `#minecraft:wool`.
  - `hatShiftClick` (off): shift-clicking something that may be worn sends it to a bare head, the way it sends a helmet.
  - `hatMobs` (off): a mob that picks up loot puts something that may be worn on its bare head rather than in its hand.

  Hats and Server Hats are replaced and not loaded beside it; Advanced Accessory System, which does more, is left to run alongside.
- `pointing` (on), the one already on: **Z** and `/point` outline things for everyone, until an op turns it off.
- `requestSeconds` (60, from 10 to 600): how long every mod's requests between players stand, a teleport or a follow, before they withdraw themselves.

Each player has one setting of their own here, `showOnMaps` (on): turned off, they are left off every map that asks, the minimap and the web map, their home included.

Mods mark places for every map through Pandorical: shared places, portals, ships, villages, photos. Each map that reads the marks (Map++'s minimap and Web Map) shows them without knowing the mod that made them, and every map keeps the same rules: a place kept for some players is on nobody else's map, a home is gone while its owner hides from maps, an area a mod hides (Web Map's hidden areas) has no marks on any map, and a player still held at the gate sees none.

## The mod menu

Every mod on the server, in-game. A **Mods** button on the pause menu and the options menu opens it on a Pandorical client: the mods down the left, and the chosen one on the right with its description, its settings if it has any, and its readme, read straight out of its jar: every mod in this suite ships its README beside its licence. `/pandorical mods` opens the same screen, or lists the mods as text on a vanilla client. The screen is built to the size of the window it will show in, so a readme gets the room the window has. The readme is rendered by block: titles with a rule beneath, list items hanging off their markers, code in an inset with its spacing kept, quotes with a bar down their side, tables as a list of their rows. A mod that added commands has a **Commands** tab listing every form of each with its arguments, the ones only an op may run under their own heading; a mod that claimed keys has a **Keys** tab showing what each is bound to now, where pressing its button and then a key rebinds it, and Escape clears it.

A mod's settings sit in sections by whose they are: **Your settings**, kept on this server for the player alone; **Your client's settings**, kept by the player's own game wherever they play; and **Server settings**, one value for everyone, which only an op is shown. `/pandorical settings` opens the menu on a mod with settings, or lists them as text on a vanilla client, where `/pandorical settings <mod> <key> <value>` changes them; `/pandorical settings list` lists them as text anywhere. From the server console, or over RCON, the same commands list and change the server settings, so a server's choices can be scripted; a player's own settings stay theirs, and a server setting set while hidden, such as one that waits on another, is kept until it takes effect. Anyone can run these, but a server setting is listed only to ops and refused to anyone else. A switch takes `on` or `off`, a colour `#RRGGBB`, and a list `add <entry>`, `remove <entry>` or `clear`; `/pandorical settings reset <mod> [key]` puts one setting, or all of a mod's, back to its default.

On the page, numbers, text and colours are typed into fields and kept as they are typed; one that will not do is said under the setting and not kept. A list's entries are edited in place, with **Remove** beside each and a field to add one. A setting that has a default gets a reset button beside it while it differs, and each section **Reset all**. Settings can sit under headings that fold away, and one that waits on another is shown greyed out until it can be changed. A change that waits for a restart says so.

### The mods screen

`/pandorical mods` lists everything you are running, in three groups: **on this server**, **on your client**, and **switched off**. A server mod is the server's business and is shown for reference; a mod of your own carries a **Disable** button, and one you have switched off carries **Enable**.

A search box above the list narrows it by name, id, author or description as you type. Your own mods show their icons, where the mod keeps one among its game assets. A mod's readme tab opens with its licence, its contributors, the mods bundled inside it, and its links (homepage, issues, source, and any it declared for Mod Menu, such as a donate link), and pressing a link asks before your browser opens it. **Mods folder** under the list opens your own mods folder.

Without a server offering that screen, on the title screen or on a server without Pandorical, the same **Mods** button opens your game's own list instead: every mod you are running and every one you have switched off, with the same search, readme, licence, contributors, links and Disable or Enable. A mod with settings of your client's own gets a **Settings** button there, so they can be changed before joining anything. On either screen, a mod that declared a config screen for Mod Menu gets a **Configure** button that opens it, so those mods' settings stay in reach without Mod Menu installed. With Mod Menu installed, its own button and list take the title screen and the pause screen of a server without Pandorical, and Pandorical's stay away. For this Pandorical carries a copy of Mod Menu's API, under Mod Menu's MIT licence (in the jar as `LICENSE_modmenu`); with Mod Menu installed, it hands every question to Mod Menu, so Mod Menu works as it would alone. There is no update checker.

Switching off renames the jar to `.disabled`, which is the only thing the loader understands (it takes what it finds at startup and there is no unloading afterwards), so nothing changes until you restart, and the message says so. A disabled jar is invisible to the loader, so its name and version are read out of the jar itself; a mod you switch off does not vanish from the screen that switched it off.

For that screen to list anything, your client tells the server which mods you have: their names and versions, and the names of the jar files, including the ones you have switched off. For the mods it is running it also sends what each says about itself in its own `fabric.mod.json` and readme: description, readme, authors, contributors, licence, links, and where its icon sits in the jar, and the names and versions of the mods bundled inside it. Nothing else is read from inside the files. A server can ask you to switch one off or back on, but it cannot do it itself: the question is always yours to answer, it always names the file, and Pandorical's own jar is not on offer: switching that off would take away the screen that switches it back.

### What is running here

The first time you join a server running Pandorical, a notice offers you **the brief**: every mod on the server in a line each, saying what it is rather than what changed in it. It waits in your tray rather than taking your first minute, and at the end it offers the mods screen for anything you want to read properly.

It is offered on each visit until you have read it. `/pandorical brief` brings it back whenever you want it, and `/pandorical changes` shows what changed since you were last here, or, with nothing new, what each mod changed last.

A server can speak first, in a word of its own: what kind of place it is, ahead of the mods, and news of its own, which `/pandorical changes` puts ahead of every mod's. The mods are listed under headings they choose for themselves, with libraries and performance mods last, under **Under the hood**.

### Action menus

Also on Pandorical's page, under your client's settings: **Action menus**, whose **Edit...** opens an editor for your own grids of buttons. Give a menu a name and a key; fill it with buttons, each with an icon (any item, found by searching or taken from your hand), a label shown when you point at it, and what it does: **run a command**, as if you had typed it, with your own permissions; **press a key**, any key in the controls screen, other mods' keys included; or **open another menu**, so menus can be pages of one another, and a page needs no key of its own. Press the menu's key with nothing else open and the grid comes up in the middle of the screen; click a button to do it. Escape goes back a page, and the key you opened with puts them all away. A key that opens something of the game's own when pressed leaves the menu shut rather than covering it.

**One key opens all of them.** **J** by default, **d-pad up** on a controller, and rebindable as "Open action menus" in the controls screen like any other key. It opens **Menus**, a menu whose buttons are the other menus, each wearing the first thing on it, after anything a mod here has put on the first page itself, such as Learning Blocks. A menu you reach for constantly can still have a key of its own; this is so the rest do not each need one.

**You do not have to start from nothing.** Some menus are the server's, and they are there the moment you join: **Game**, for corners of the vanilla game worth reaching for (its **Perspective** is a page of the three views, first person, behind and in front, picked outright rather than stepped through), **Server**, which starts with **About this server** (the brief), **What's new**, **Mods**, **Settings** and **Notices** and then has what the mods here have put forward, and one more for each mod with enough to fill a grid of its own: Emotes, or Arena. On **Menus** the mods' menus come first, in order of name, then Server, then Game.

What is on them is chosen, not swept up. An action menu is for the useful but less common: the thing you would otherwise have to remember a command for. Anything you do constantly (your inventory, chat, petting an animal) is already faster on the key it is bound to, so it is not here. A menu that mirrored the controls screen would only be a slower controls screen.

These are rebuilt from the server every time you join, so they are never out of date: a mod that adds a button has added it for everybody, and a mod that goes away takes its buttons with it. That also means they are not yours to edit. The one thing about them that is yours is the key you open them with, which is remembered for you in `config/pandorical/action-menu-keys.json`.

**Anything you read about, you can keep.** Every mod's page in the mods screen has a **Commands** tab listing what it offers, and beside each command that needs no arguments there is an **Add** button: press it and you are asked which of your menus it should go on, or offered a new one. A command the mod also promotes arrives with the name and icon that mod chose for it; anything else arrives as itself, ready to rename. Commands taking a `<placeholder>` have no Add button, because a button sends one fixed string and gives nobody anywhere to type the rest.

**To make one of your own, take what you like from theirs.** The editor's **Add what this server offers...** lists every promoted button, grouped by where it came from, so building your own grid is a few clicks rather than typing commands and hunting items to stand for them. What is on offer is whatever the server you are on promotes, and it is forgotten when you leave.

**Your own** menus are your client's, not the server's: kept on your machine in `config/pandorical-action-menus.json`, one set per account, so they come with you to every server you play on from that machine and two players sharing one keep their own. The server's menus are not in that file at all, and the only part of them that is yours (the key each one opens with) is kept beside it in `config/pandorical/action-menu-keys.json`.

## Trust

Ops decide, player by player, who may do four things: fight other players, use fire and lava, use explosives, and hurt other people's animals. `/pandorical trust` opens the page for it on a Pandorical client: everyone's defaults on the first row, then every player the server has seen, online first, each switch stepping through **default**, **off** and **on**.

| Switch | What it covers |
|---|---|
| PvP | Hurting other players and being hurt by them. Off for either player means neither way, so nobody is made a target who cannot hit back |
| Fire and lava | Flint and steel and fire charges on a block, pouring lava, and fire a mod sets for a player |
| Explosives | Lighting TNT by hand or by a burning arrow or fire charge, placing end crystals, setting off a bed or respawn anchor where it explodes, and setting a wither skeleton skull on soul sand or soil |
| Others' animals | Hurting a pet or mount that is somebody else's, a villager, or a creature with a name |

A player's own choice wins over the default. PvP's default is the server's own `pvp` gamerule, so the first row's PvP switch is the gamerule itself; the other three default to on, and are also on Pandorical's server settings. A server nobody touches plays exactly as before. What is refused is the deliberate act by hand; fire spreading and redstone reaching TNT are the world's, and not traced back to anyone.

Without the screen, the same is `/pandorical trust <player> <pvp|fire|explosives|animals>
<on|off|default>` for one player, online or not, and `/pandorical trust everyone <switch> <on|off>`
for the defaults. Ops only.

## For server owners

Installing it, speaking for your server, the mods it works with and the ones it replaces, and building on it.

### Installation

Fabric, plus Fabric API. Drop the jar in `mods/` on the client, and in `mods/` on the server if you run one.

For a crash nobody can reproduce, rename the jar so its name contains `diagnostic`. It then writes `logs/pandorical-trace.log` (each startup step and mixin applied, and where the game's threads are) and has the JVM keep `logs/pandorical-jvm.log`; the run before is kept as `pandorical-trace-previous.log`.

### Speaking for your server

The `README.md` in your server's folder is its own voice, read when it starts. Everything else a player reads on arrival is a mod's, written once for every server that runs it; this is for what only yours knows. A server that follows an ender pack gets the pack's readme there on its own.

```markdown
# The house

Nothing here punishes you for playing. The map is at map.example.net.

## News

- 2026-12-09: We moved to Minecraft 26.4.

## For server owners

How to join and run the pack: players never see this part.
```

- Players are shown what a mod's readme shows them: everything above `For server owners` (or `Setting it up`).
- The title is the server's name, and the text under it heads the brief.
- Each `News` item starts with its date, year first. A returning player is shown the ones dated after their last visit, ahead of every mod's.

### Works with other mods

Where another mod already does one of Pandorical's jobs and does more, Pandorical leaves the job to it: LambDynamicLights (dynamic lights) and Mod Menu (the mods list on the title screen). Its manifest lists them as conflicts, so the loader says so at startup; nothing breaks. The setting each stands in for is hidden, and for Mod Menu, Pandorical's title screen button. With LambDynamicLights, a structure such as a ship is drawn block by block, and there a miniature built to be drawn full scale shows as tiny blocks.

Where Pandorical does everything another mod does, the game will not start with both, and Pandorical takes over what was set in the other on its first start without it: Clumps (clumping XP orbs, which an op turns on, since Clumps keeps no settings to read), Get It Together, Drops! (its radius and whether it looks up and down, from the world's `serverconfig`), Drop Stacker (its reaches, whether it merges on spawn, and its blacklist and whitelist; its piles past a stack and their count labels are not kept, and any it saved are split back into ordinary stacks where they lie), SleepWarp (turned on, with its speed and everything it sped up), Status Effect Bars (its colours and layout), Status Effect Timer and Minimal Effect HUD (nothing to take over: their text and green-to-red bars are settings of the effect timers), Chat Heads (where faces go and how senders are found, nicknames included), and More Culling (whether it culled leaves, its item frame level of detail as the distance items in frames are drawn within, and its rain, sign and map culling as the one switch; its other options have no counterpart and are left behind).

Lithium's faster portal search (`mixin.ai.poi.fast_portals`) replaces the code Pandorical's portal pairing builds on, and with both the server stops at startup. Pandorical turns that one Lithium option off itself, through `lithium:options` in its `fabric.mod.json`, so there is nothing to configure and the rest of Lithium stays on. Player Portals and PvP Dimensions build on the same search and do the same.

### Mods that use it

About a hundred mods are built on Pandorical, all at [github.com/fatlard1993](https://github.com/fatlard1993). The ones where you will see it most:

- [village-mail](https://github.com/fatlard1993/village-mail): a postal system with a full mailbox interface and an unread-mail badge
- [village-quests](https://github.com/fatlard1993/village-quests): villager dialogue and quest screens
- [player-trade](https://github.com/fatlard1993/player-trade): player-to-player trading windows
- [fletch-craft](https://github.com/fatlard1993/fletch-craft): a working fletching table with its own crafting layout
- [map-plus-plus](https://github.com/fatlard1993/map-plus-plus): map and compass slots on the inventory screen, and a live minimap
- [chest-utils](https://github.com/fatlard1993/chest-utils): sort and transfer buttons on every chest, and sixteen colours of paint on the chests themselves

### For mod developers

Your mod stays server-side and describes what it wants drawn. Pandorical does the rest, so you ship no client code.

See [DEVELOPMENT.md](DEVELOPMENT.md) for the API, the capability handshake, the settings a mod can put on its page of the mod menu, and the two string mistakes that fail silently. A mod moving its config off Cloth Config has [MIGRATING-FROM-CLOTH.md](MIGRATING-FROM-CLOTH.md).

For a worked example, [pandorical-demo](https://github.com/fatlard1993/pandorical-demo) puts every component type in one screen and every world capability in one frame, and it is where the screenshots on this page come from.

Mods ask through `PandoricalApi.trust()`: `may(player, what)` before doing one of these things their own way, and `mayHurt(attacker, target)` before harming something the game would not check. A place with PvP rules of its own, such as an arena, registers with `pvpDecidedElsewhere`.

A mod says what it is in `pandorical.changelog.json`: an `overview` for the brief, a `group` to be listed under, and a note per released version. A readme's play comes first and its operator text goes under a `## For server owners` section, which players are not shown in game. A client-only mod has no server owner, so its install and config go under `## Setting it up`, left out the same way.

### License

MIT, see [LICENSE](LICENSE).
