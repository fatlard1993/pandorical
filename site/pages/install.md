# A server asked you to install Pandorical

It lets that server draw screens, blocks and creatures that Minecraft has no way to show you by itself. You install this one mod, and never the server's own.

## What you need

- Minecraft: Java Edition, the version the server runs.
- [Fabric](https://fabricmc.net/use/installer/), the mod loader, for that same version.
- [Fabric API](https://modrinth.com/mod/fabric-api), which most Fabric mods need, for that version too.
- [Pandorical](https://fatlard1993.github.io/ender-index/mod/github/fatlard1993/pandorical). Its page on ender index has every release with the Minecraft version it is for, and what a scan of its code found.

## Putting it in

1. Run the Fabric installer once. It adds a Fabric profile to the Minecraft launcher.
2. Put the Pandorical and Fabric API jars in the `mods` folder of your game's folder, making it if it is not there. That is `%appdata%\.minecraft\mods` on Windows, `~/Library/Application Support/minecraft/mods` on a Mac, and `~/.minecraft/mods` on Linux.
3. Start the game with the Fabric profile. There is now a **Mods** button on the title screen, in the options and on the pause menu. That is how you know it worked.
4. Join the server.

If you use a launcher that keeps separate instances, such as Prism, the Modrinth App or [ender](https://fatlard1993.github.io/ender-index/get), make a Fabric instance for the server's version and add the two mods there. The launcher takes care of the folders.

## The first time you join

A server running Pandorical offers you **the brief**: every mod it has, a line each. It waits as a notice, so you can look around first. Press **N** to open it.

![The notice tray: three notices waiting, a still-here check, a teleport request from the nether, and the village's post, each with its answers](../../screenshots/notices.jpg)

Two more keys are worth knowing. **Z** points at whatever you are looking at, for everyone nearby. **J** opens the action menus: buttons for things the server's mods offer. All of them can be changed in the controls screen, under "Pandorical".

## If it does not work

- **The server turns you away as you connect.** If it asks for a newer Pandorical, it names the version: replace the jar in your `mods` folder with that one or a later one.
- **The game will not start, and names another mod.** Pandorical does the whole job of a few mods, such as Chat Heads and Clumps, and will not start beside them. Take the other one out, and Pandorical picks up its settings where it had any. [Which mods, and what it takes over](../../docs/works-with-other-mods.md).
- **There is no Mods button.** The game was started without Fabric, or the jars are in another game's folder.

## What it tells the server

Pandorical sends the server a list of the mods in your game, so its mods screen can show them to you: their names, versions and file names, and what each says about itself. A server can ask you to switch one of your mods off, and only you can say yes. [Exactly what is sent](../../docs/mod-menu.md#the-mods-screen).

## Do I need it?

<!-- README: Do I need it? -->

## Taking it out

Delete the jar from `mods`. It adds nothing to your worlds, so nothing is left behind in them.
