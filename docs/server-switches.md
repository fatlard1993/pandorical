# What a server can switch on

Pandorical's own page has these server settings, each leaving the game as vanilla has it until an op changes it or a mod on the server asks otherwise. Immersive portals also has a client setting of your own (on), which only ever does anything on a server that has them.

- `immersivePortals` (off): a nether portal shows what is past it through the swirl and you step through in half a second instead of four, the change of world drawn as one swirl rather than a loading screen, with a squelch going in and coming out (it pairs portals too, unless an op has turned pairing off).

  ![A nether portal in a field, with the nether past it showing through the swirl](../screenshots/portal-view.jpg)

- `pairNetherPortals` (off): each nether portal remembers the one its first traveller came out of, both ways round, and a trip home comes out where it went in.
- `endReturn` (off): the End's exit portal puts you out beside the End portal you came in by rather than at your bed, and at your bed only if that portal is gone.
- `clumpExperience` (off): XP orbs of any value merge into one that a touch takes whole.
- `itemMergeRadius` (5, in tenths of a block, vanilla's reach, up to 160) and `itemMergeVerticalRadius` (0, level only, as vanilla): how far apart dropped stacks merge, across and above and below, never through a block. `itemsMergeOnDrop` (off) merges a stack the moment it lands rather than on its next look round. `itemsNeverMerge` lists item ids or `#tags`, of items or of the blocks they place, that never merge, and `itemsMergeFromAfar`, when not empty, lists the only ones that merge from further than vanilla. An item in the tag `#pandorical:drops_never_merge` never merges either, and one in `#pandorical:drops_merge_as_vanilla` merges only as close as vanilla's; Get It Together, Drops!'s `#getittogetherdrops:do_not_combine` and `#getittogetherdrops:ignore` count the same, so a data pack written for it still works.
- `itemTrackingRange` (0, meaning vanilla's 96 blocks): how far off players are sent dropped items and orbs; vanilla clients see only the bigger orbs.
- `sleepSpeedsNight` (off) and `sleepSpeed` (40): sleeping speeds the night up instead of skipping it, the more players asleep the faster, up to that many times with everyone asleep, the sky turning smoothly even on a vanilla client; a thunderstorm is still slept through the vanilla way. Under **Sleeping, in more detail**, folded: waiting for the `playersSleepingPercentage` gamerule before speeding up (off, so one sleeper is enough), how much a few sleepers count (0.5, in proportion to the share asleep), a countdown in the action bar (on), and what else keeps pace with the night near players: crops and plants (on), furnaces, hoppers and other block entities (off), snow settling (on), water freezing (on), lightning (on), game time and scheduled functions (off), and animals and monsters (off), each at a share of the night's pace (25 percent).
- Under **Dreams**, shown once a mod on the server adds a dream: `dreams` (off), `dreamChance` (10 percent a night) and `dreamChanceGrowth` (5 percent more for every night slept without one): a player who sleeps in the overworld may wake in a dream, their things put aside until they wake and only the dream's keepsakes coming back. Each dream added has its own switch and a weight from 0 to 100 against the others. A dreamer wakes by the wake key (U), `/wake`, a fall or a blow that would kill (alive, as they lay down), and counts as asleep, so their night passes as a sleeper's would; from dawn they no longer count, however long they dream on.
- `rainGrowth` (off) and `rainGrowthTicks` (1, up to 8): a crop under open sky in the rain gets that many extra growth ticks; light and moisture still decide. What counts is the block tag `#pandorical:rain_grown`, which takes in `#useful-hoe:rain_grown`. Useful Hoe asks for it on.
- `unattendedKillXp` (off) and `unattendedKillPercent` (75): a mob that dies with no player's hand in it, to a fall, lava, a golem or a trapdoor, drops that share of the XP a player's kill would. XP Crush asks for it on.
- `wearAnything` (off): anything can be put on the head, a block, a tool, a fish, by placing it in the helmet slot of the inventory, with `/hat`, which swaps what is in your hand with what is on your head, by using it on an armour stand's head, or from a dispenser onto a bare head in front of it. On an anvil it takes a helmet's enchantments from a book, and a hat cursed with binding stays on outside creative.

  ![A player in a field with a jukebox on their head](../screenshots/hat-of-anything.jpg)

  - `hatListAllows` (what may not be worn) and `hatList` (empty): the list names either what may not be worn or the only things that may, as item ids or `#tags` of items or blocks, such as `#minecraft:wool`.
  - `hatShiftClick` (off): shift-clicking something that may be worn sends it to a bare head, the way it sends a helmet.
  - `hatMobs` (off): a mob that picks up loot puts something that may be worn on its bare head rather than in its hand.

  Hats and Server Hats are replaced and not loaded beside it; Advanced Accessory System, which does more, is left to run alongside.
- `tooExpensive` (on, as vanilla): an anvil refuses work of 40 levels or more as Too Expensive. Off, it does the work at its full price.
  - The price still climbs with every job on an item, as vanilla's does, so old gear gets dear but is never refused.
  - A rename on its own still costs 39 levels at most.
  - A stack in the first slot is still refused: vanilla prices enchanting one at 40 to rule it out, since one book would enchant every item in the stack.
  - **Without Pandorical**, a player's anvil still says "Too Expensive!" in red where the price would be, because the vanilla screen decides that for itself and a server cannot change it. The result is there and can be taken by anyone with the levels, but the screen never says how many it takes. With Pandorical the price shows as usual.

  Mods that only lift this cap are replaced and not loaded beside it, and those that do more are left to run alongside: both are listed in [Works with other mods](works-with-other-mods.md).
- `pointing` (on), which is Pandorical's own and starts on: **Z** and `/point` outline things for everyone, until an op turns it off.
- `requestSeconds` (60, from 10 to 600): how long every mod's requests between players stand, a teleport or a follow, before they withdraw themselves.

Each player has one setting of their own here, `showOnMaps` (on): turned off, they are left off every map that asks, the minimap and the web map, their home included.

Mods mark places for every map through Pandorical: shared places, portals, ships, villages, photos. Each map that reads the marks (Map++'s minimap and Web Map) shows them without knowing the mod that made them, and every map keeps the same rules: a place kept for some players is on nobody else's map, a home is gone while its owner hides from maps, an area a mod hides (Web Map's hidden areas) has no marks on any map, and a player still held at the gate sees none.
