# Building a mod on Pandorical

Your mod runs on the server and says what it wants drawn: a screen, an overlay, a block, a key, a creature. Pandorical carries that to each player and draws it. You write no client code and no mixins, and your players never install your mod.

![Every kind of component on one screen: text, buttons, a text field, slots, item icons, a scrolling list, a map and the player's inventory](../../screenshot-components.png)

## A screen in a few minutes

You need Java 25, git, and a place to put two folders side by side. Pandorical is not on a Maven repository, so a mod builds against a copy of it next door:

```sh
git clone https://github.com/fatlard1993/pandorical
mkdir hello-screen && cd hello-screen
cp -r ../pandorical/gradlew ../pandorical/gradlew.bat ../pandorical/gradle .
```

Four files make the mod.

`settings.gradle`:

```groovy
pluginManagement {
    repositories {
        maven { url "https://maven.fabricmc.net/" }
        mavenCentral()
        gradlePluginPortal()
    }
}

rootProject.name = 'hello-screen'

include ':pandorical'
project(':pandorical').projectDir = new File(rootProject.projectDir, '../pandorical')
```

`build.gradle`, which takes its versions from Pandorical, so the two always agree. Only Loom's is written here, and it has to be the one in Pandorical's own `build.gradle`:

```groovy
plugins {
    id 'net.fabricmc.fabric-loom' version '1.19.7'
}

version = '0.1.0'

def pandorical = new Properties()
file('../pandorical/gradle.properties').withInputStream { pandorical.load(it) }

dependencies {
    minecraft "com.mojang:minecraft:${pandorical.minecraft_version}"
    implementation "net.fabricmc:fabric-loader:${pandorical.loader_version}"
    implementation "net.fabricmc.fabric-api:fabric-api:${pandorical.fabric_version}"
    implementation(project(':pandorical'))
}
```

`src/main/resources/fabric.mod.json`:

```json
{
  "schemaVersion": 1,
  "id": "hello-screen",
  "version": "0.1.0",
  "name": "Hello Screen",
  "environment": "*",
  "entrypoints": { "main": ["hello.HelloScreen"] },
  "depends": { "fabric-api": "*", "pandorical": ">=15.0.0" }
}
```

`src/main/java/hello/HelloScreen.java`:

```java
package hello;

import java.util.Map;

import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.ScreenBuilder;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

public class HelloScreen implements ModInitializer {
    private static final String SCREEN = "hello-screen:hello";

    @Override
    public void onInitialize() {
        PandoricalApi.screens().onAction(SCREEN, "ok", (player, data) -> {
            player.sendSystemMessage(Component.literal("Clicked."));
            String open = PandoricalApi.getOpenScreenId(player.getUUID());
            if (open != null) PandoricalApi.screens().close(player, open);
        });

        CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) ->
            dispatcher.register(Commands.literal("hello").executes(context -> {
                open(context.getSource().getPlayerOrException());
                return 1;
            })));
    }

    private static void open(ServerPlayer player) {
        if (!PandoricalApi.isAvailable(player)) return;

        ScreenBuilder screen = new ScreenBuilder(SCREEN).size(176, 100).title("Hello");
        screen.panel("back", 0, 0, 176, 100, Map.of("border", "beveled"));
        screen.text("greeting", 8, 24, "Hello from the server.");
        screen.button("ok", 8, 60, 60, 20, Map.of("label", "OK"));

        PandoricalApi.screens().open(player, screen.build());
    }
}
```

Start a game with `./gradlew runClient`, make a world, and type `/hello`. The first build takes several minutes, because Gradle fetches Minecraft. `./gradlew build` leaves the jar for a server in `build/libs`.

## Next

- [The API](../../DEVELOPMENT.md): screens, HUD, blocks, items, creatures, keys, moving structures, settings, and the rest, each with the code for it. Read [the strings that fail silently](../../DEVELOPMENT.md#strings-that-fail-silently) before your second screen.
- [Moving off Cloth Config](../../MIGRATING-FROM-CLOTH.md), if your mod has a config already. Its page in the mod menu then also works for players without Pandorical, as commands.
- A finished one to read: [Player Trade](https://github.com/fatlard1993/player-trade) is small and mostly one screen, and [Village Mail](https://github.com/fatlard1993/village-mail) has several.

## What your readme does in the game

A mod's readme is shown to players inside the game, so it is worth writing for them. What it is and how to play comes first. Anything for whoever runs the server goes under a `## For server owners` heading, which players are not shown. A `pandorical.changelog.json` beside your `fabric.mod.json` tells returning players what changed. [What goes in it](../../DEVELOPMENT.md#what-changed-since-last-time).

## Asking first

Pandorical keeps [who may fight, burn and blow things up](../../docs/trust.md) for every mod on the server. Call `PandoricalApi.trust()`: `may(player, what)` before doing one of those things your own way, and `mayHurt(attacker, target)` before harming something the game would not check.

## Stuck?

[Open an issue](https://github.com/fatlard1993/pandorical/issues) and say what you are trying to draw.
