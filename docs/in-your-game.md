# On its own, in your game

These need nothing from the server. Each is on Pandorical's page of the mod menu, under your client's settings.

- **Dynamic lights** (on): a torch in hand or worn, a glowing item on the ground or in a frame, a burning or glowing mob, a blaze, glow squid, magma cube or allay, a fireball, a falling block lit like its block, and a creeper about to explode light what is around them; flames go out underwater, and how often lights move, whether mobs and your own light count, and how creepers and lit TNT glow are settings. Left to LambDynamicLights when that is installed.

  ![A field at night, lit in a circle around a player holding a torch](../screenshots/dynamic-lights.jpg)

- **Effect timers** (on): a bar on each status effect icon, on the HUD and in the inventory, showing how much of the effect is left; its colour is the effect's own, green, red or blue by whether the effect is good, bad or neutral, green through yellow to red by how much is left, or colours of your own, and on each screen it can be turned off, run any of four ways, sit along either edge and be made thicker, shorter or shifted; it can hide while more than so many seconds are left, and a beacon's effects get one always, never, or once you have left the beacon; none for infinite effects. On the HUD each icon also writes its time left, compact as 45, 1m or 2h, as a clock, or in seconds, with infinite effects as ∞, and its level as a numeral in the corner, in a colour of your own and with or without a shadow; either can be turned off.

  ![Six effect icons at the corner of the HUD, each with its time left, its level, and a bar along its edge](../screenshots/effect-timers.jpg)

- **Shield lowered** (0 for each hand, in percent: how far below its usual place a shield in that hand is held in first person, so it hides less of the view; at 100 only its rim shows above the hotbar; left to ShieldScaler or Custom Shield Scale when one is installed), and **shield hidden until raised** (off).
- **Container habits** (on): dragging with an empty hand moves every stack you cross, though a crafting, furnace or trade output only with shift held, so a stray drag does not spend a stack of ingredients. `container_habits=false` in `config/pandorical-client.properties` turns it off.
- **Deep stacks**: on a server whose stacks go past the usual limit, as with Stackz, a stack dragged over slots that already hold that many still shares itself out among them, and shift with a double click still sends every one of a kind.
- **Culling**, so the game has less to draw. What Pandorical draws for a server is culled the way the game culls its own blocks: a structure or model out of view is not drawn, and the faces hidden between its blocks are skipped. Then three settings:
  - **Leave out what is out of sight** (on): rain and snow out of view, beacon beams out of view, sign text seen from behind its board, and a map seen from behind its frame. Nothing on screen changes.
  - **Leaf culling** (off): leaves and mangrove roots walled in on every side are not drawn, keeping a one-block shell so a canopy shows no daylight through its gaps. A mod on the server can turn it on for everyone. It works under Sodium as under the game's own renderer.
  - **Items in frames drawn within** (0, in blocks): items in item frames further away are not drawn, which spares a wall of them; 0 draws them at any distance.
- **Load guard** (on, Windows only): for the first three minutes after launch and the first ninety seconds of each join it keeps the JVM's own log and samples its threads, which stopped a native crash some Windows players hit while loading. It is kept in `config/pandorical/load-guard.properties` as `enabled`.

Faces in chat puts each sender's face beside their chat message, and needs nothing from the server. By default the face goes just before the sender's name, wherever the server's chat format puts it; it can go at the start of the line instead, with other lines moved over to match. When the server says who sent a message, that player's face is used. When it does not, as with many chat plugins and Discord bridges, the sender is worked out from the online players' names, tab list names and nicknames in the message. Finding the sender can be limited to the server's word only or to the text only, and nicknames can be added by hand or learned from EssentialsX's `/realname`. Online players' faces also show in the command suggestions list. The space after the face, a shadow and a slightly raised hat layer are settings too, under **Faces in chat** on Pandorical's client settings. A server can turn faces off with a resource pack carrying the same opt-out file Chat Heads reads, `assets/chat_heads/disable`.

![Four players talking in chat, each line with its sender's face before their name](../screenshots/faces-in-chat.jpg)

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
