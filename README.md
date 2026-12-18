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
- **Moving structures**, like a ship built out of blocks that sails as one piece, which you can stand and walk on while it sails and turns.
- **Models a block across**: a structure drawn at a scale, so a whole build shows as a model on a shelf.
- **Pointing at things**: press **Z** (or type `/point`) and whatever you are looking at, a block or a mob, is outlined for everyone nearby in your colour for a few seconds.
- **Mobs in a different shape**: a server's mod can redraw a mob with its own model, or with its own parts resized and moved, and it still walks and fights as before.
- **New mobs**, with nothing to install but Pandorical: a server's mod can add an animal of its own, and you meet it in its own skin, built on a vanilla mob the game already knows how to move.
- **Extra squares and buttons on your own inventory screen**: a slot that only takes a map, a compass slot beside it, a button that tidies your pack. They sit in the vanilla panel and behave like the rest of it.

None of that is content of Pandorical's own: no items, no blocks, no recipes, nothing added to a world. Everything above comes from a mod on the server.

## Do I need it?

- **Playing on a server that uses it**: yes. A server whose mods add blocks, items or creatures turns a game without it away as it connects. One whose mods only change how things behave lets you in, and a screen or overlay you would have seen is simply not there, or a mod tells you in chat that it needs Pandorical.
- **Playing on a vanilla or unrelated server**: the handshake never happens and nothing is drawn for the server, but everything under **On its own, in your game** works as it does anywhere, and sixteen rebindable "Pandorical Action" rows wait in your controls screen until a server names them.
- **Running a server**: install it on the server too, alongside whichever mods depend on it. It is the one mod in this suite that belongs on both sides.

## On its own, in your game

These need nothing from the server. Each is on Pandorical's page of the mod menu, under your client's settings: dynamic lights, effect timers, a lowered shield, container habits, culling, faces in chat, screen overlays, dark loading screens, richer ambience and inventory sounds.

## The mod menu

Every mod on the server, in-game. A **Mods** button on the pause menu and the options menu opens it on a Pandorical client, with each mod's description, its settings if it has any, and its readme. The first time you join a server running Pandorical, a notice offers you **the brief**: every mod on the server in a line each. **J** opens **Menus**, your action menus and the server's.

## Learn more

- [What a server can show you](docs/what-a-server-can-show-you.md): everything a server's mods can draw through Pandorical, in full.
- [On its own, in your game](docs/in-your-game.md): every setting that works wherever you play, from dynamic lights and effect timers to screen overlays and richer ambience.
- [What a server can switch on](docs/server-switches.md): the server settings an op can turn on for everyone, from immersive portals and sleep that speeds the night to a hat of anything, and the marks mods put on every map.
- [The mod menu](docs/mod-menu.md): settings and their commands, the mods screen and switching mods off, the brief, and action menus.
- [Trust](docs/trust.md): who may fight other players, use fire, lava and explosives, and hurt other people's animals.
- [Works with other mods](docs/works-with-other-mods.md): the mods Pandorical leaves a job to, the ones it replaces and takes the settings of, and Lithium's portal search.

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

Where another mod already does one of Pandorical's jobs and does more, Pandorical leaves the job to it, and where Pandorical does everything another mod does, the game will not start with both. Which mods, and what is taken over from each, are in [Works with other mods](docs/works-with-other-mods.md).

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
