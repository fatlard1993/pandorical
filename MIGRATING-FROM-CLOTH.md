# Moving a config from Cloth Config to Pandorical

Pandorical keeps a mod's settings on its page of the mods menu: on the title screen, on any
Pandorical server, as forms for Bedrock players through Geyser, and as `/pandorical settings` for
a vanilla client. This guide takes a mod that uses Cloth Config, either AutoConfig or the
`ConfigBuilder` screen, and moves it across. The settings API itself is in
[DEVELOPMENT.md](DEVELOPMENT.md#settings).

What you drop: the dependency on `cloth-config2`, the `modmenu` entrypoint that built the screen,
and the screen code. What you keep: your config class, and your players' config files.

## From AutoConfig

AutoConfig and Pandorical's config files work the same way: a class of plain fields whose initial
values are the defaults, saved as JSON beside the game. Swap the registration and the annotations.

```java
// Before
AutoConfig.register(MyConfig.class, GsonConfigSerializer::new);
MyConfig config = AutoConfig.getConfigHolder(MyConfig.class).getConfig();

// After, at client init
ConfigFile<MyConfig> file = PandoricalClientApi.config("my-mod", "My Mod", MyConfig.class);
MyConfig config = file.get();
```

For a server config, `PandoricalApi.config(...)` at init: the fields become server settings,
shown to ops.

**The file carries over.** Pandorical's file is `config/<modId>.json`, the fields by name, which
is what `GsonConfigSerializer` writes for `@Config(name = "<modId>")`. If your `@Config` name
differs from your mod id, rename the file once at startup before calling `config(...)`. Jankson,
TOML and YAML files are not read: load the old file yourself once, copy its values onto
`file.get()`, call `file.save()`, and delete it.

| AutoConfig | Pandorical | Notes |
|---|---|---|
| `implements ConfigData` | nothing | Any class with a no-argument constructor |
| `@Config(name = ...)` | the `modId` given to `config(...)` | Names the file |
| `@ConfigEntry.Category("x")` | `@Section("x")` on the category's first field | One page with headings, not tabs |
| `@ConfigEntry.Gui.Tooltip` | `@Entry(description = "...")` | The line under the label; always shown |
| `@ConfigEntry.Gui.PrefixText` | `@Note("...")` | A paragraph before the field |
| `@ConfigEntry.BoundedDiscrete(min, max)` | `@Range(min = ..., max = ...)` | `step` too, and on `double` and `float` |
| `@ConfigEntry.ColorPicker` | `@Color` on an `int` | `allowAlpha = true` is `@Color(alpha = true)` |
| `@ConfigEntry.Gui.EnumHandler` | nothing: an enum is a choice | Always a button that cycles; `@Label` names a constant |
| `@ConfigEntry.Gui.RequiresRestart` | `@Restart` | |
| `@ConfigEntry.Gui.Excluded` | `transient` | Static fields are skipped too |
| `@ConfigEntry.Gui.CollapsibleObject` | `@Section(value = "...", collapsed = true)` | Nested objects are not read: move their fields up into the class |
| `@ConfigEntry.Gui.TransitiveObject` | the same, without `collapsed` | |
| `@ConfigEntry.Gui.NoTooltip` | nothing | A field has no tooltip unless `@Entry` gives a description |
| `ConfigData.validatePostLoad()` | check after `config(...)` returns | Fix values on `file.get()`, then `file.save()` |
| `ConfigHolder.registerSaveListener` | `file.onChange(...)` | Told after every change from a page or command |
| Labels from `text.autoconfig.<mod>.option.<field>` | `@Entry(label = "...")`, or the field's name made readable | Plain text, not translation keys |

Field types: `boolean`, `int`, `double`, `float`, `String`, an enum, and `List<String>`. Anything
else is refused at init, naming the field. A `long` becomes an `int` or a `double`. A list of
numbers becomes a `List<String>` with a check that each entry parses.

## From the ConfigBuilder screen

A `ConfigBuilder` screen becomes declarations at init. Each `start...` call is one setting, and
the save consumer becomes its setter:

```java
// Before, inside the Mod Menu factory
ConfigEntryBuilder entries = builder.entryBuilder();
general.addEntry(entries.startDoubleField(Component.literal("Bar height"), config.height)
    .setDefaultValue(2.0).setMin(1).setMax(4)
    .setTooltip(Component.literal("In pixels"))
    .setErrorSupplier(v -> v == 3.5 ? Optional.of(Component.literal("3.5 draws blurry")) : Optional.empty())
    .setSaveConsumer(v -> config.height = v)
    .build());

// After, at client init
PandoricalClientApi.settings().group("my-mod", "My Mod")
    .decimal("height", "Bar height", "In pixels", 1, 4, 0.5, () -> config.height, v -> { config.height = v; save(); })
    .defaultsTo(2.0)
    .check((Double v) -> v == 3.5 ? "3.5 draws blurry" : null);
```

A server mod declares the same through `PandoricalApi.settings().group(...)` (each player's own)
or `.serverGroup(...)` (one value, ops only). There, `fallback` is a parameter, the store is
Pandorical's unless `backedBy` points it at yours, and options like `check` are called on the
setting the declaration returns.

| `ConfigEntryBuilder` | Pandorical | Notes |
|---|---|---|
| `startBooleanToggle` | `toggle` | |
| `startIntField`, `startIntSlider` | `number` | A field with − and + beside it |
| `startLongField`, `startLongSlider` | `number` or `decimal` | No 64-bit kind |
| `startFloatField`, `startDoubleField` | `decimal` | Give a `step`; typed values snap to it |
| `startStrField`, `startTextField` | `text` | With a `maxLength` |
| `startColorField`, `startAlphaColorField` | `color` | `alpha` true for the second |
| `startEnumSelector`, `startSelector` | `choice` | Options as id to label |
| `startDropdownMenu`, `startStringDropdownMenu` | `choice` | A button that cycles, no search; free-typed suggestions are `text` with a `check` |
| `startStrList` | `strings` | Entries added, edited and removed |
| `startIntList`, `startLongList`, `startFloatList`, `startDoubleList` | `strings` with a `check` | Each entry parsed by the check |
| `startSubCategory` | `section(title, description, collapsed)` | Settings after it belong to it |
| `startTextDescription` | `note` | |
| `startKeyCodeField`, `startModifierKeyCodeField` | not settings | Register a `KeyMapping`, which the controls screen rebinds; a server mod's keys go through Pandorical's keybinds |
| `setDefaultValue` | `fallback` (server), `defaultsTo` (client) | Gives the setting its reset button |
| `setTooltip` | the `description` | |
| `setSaveConsumer` | the setter, or `backedBy` | Called as the value changes, not on Save |
| `setErrorSupplier` | `check` | Return the reason, or null |
| `requireRestart` | `requiresRestart` (server), `restart` (client) | |
| `setRequirement` | `enabledWhen` | Shown but unchangeable until it holds |
| `setDisplayRequirement` | `shownWhen` (server) | Hidden until it holds |
| `setMin`, `setMax` | `min`, `max` | |
| `ConfigBuilder.getOrCreateCategory` | `section` | |
| `ConfigBuilder.setSavingRunnable` | your setter, or `ConfigFile.onChange` | |
| `ConfigBuilder.setTitle` | the group's `modName` | |

## What changes for players

- **Settings apply as they are changed.** There is no Save or Cancel. A value that needs a restart
  says so, and a typed value that will not do is said under the setting and not stored.
- **One page per mod**, with headings that fold, rather than a tab per category.
- **Every setting with a default has a reset button**, and each page has **Reset all**.
- **The page is in the same place on the title screen and in game:** the mods list, under the
  mod. On a Pandorical server, a client mod's settings are on the server's mods screen marked
  *this client*. Bedrock players get forms, and a vanilla client gets the command.

## What Pandorical does not offer

- Custom entry widgets, Cloth's GUI registry and providers, and animations. A setting is one of
  the kinds above.
- Dropdowns with a search box.
- Translation keys for labels: labels are plain text.
- Nested config objects: flatten them into the class with sections.
