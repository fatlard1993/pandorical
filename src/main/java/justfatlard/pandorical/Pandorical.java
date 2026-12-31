package justfatlard.pandorical;

import justfatlard.pandorical.api.Capabilities;
import justfatlard.pandorical.api.EntityRendererRegistry;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.PlayerInventoryApi;
import justfatlard.pandorical.api.PlayerInventoryApiImpl;
import justfatlard.pandorical.api.SettingsApi;
import justfatlard.pandorical.content.ContentRegistry;
import justfatlard.pandorical.drops.DropsPolicy;
import justfatlard.pandorical.login.ConfigPatience;
import justfatlard.pandorical.login.Keepsakes;
import justfatlard.pandorical.login.PandoricalSyncTask;
import justfatlard.pandorical.maprelief.MapReliefRegistry;
import justfatlard.pandorical.mixin.ServerCommonConnectionAccessor;
import justfatlard.pandorical.picture.PictureRegistry;
import justfatlard.pandorical.portal.PortalPairing;
import justfatlard.pandorical.protocol.*;
import justfatlard.pandorical.push.DeclaredMountPolicy;
import justfatlard.pandorical.portal.ImmersivePortals;
import justfatlard.pandorical.protocol.ImmersivePortalsS2C;
import justfatlard.pandorical.protocol.PortalViewS2C;
import justfatlard.pandorical.portal.FarSides;
import justfatlard.pandorical.push.DeclaredRenderPolicy;
import justfatlard.pandorical.push.PlayingAnimations;
import justfatlard.pandorical.push.SkinOverrides;
import justfatlard.pandorical.screen.PandoricalMenu;
import justfatlard.pandorical.screen.Viewports;
import justfatlard.pandorical.settings.ClientMods;
import justfatlard.pandorical.settings.ModCommands;
import justfatlard.pandorical.settings.SettingsCommand;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import justfatlard.pandorical.api.Trust;
import justfatlard.pandorical.trust.TrustBook;
import justfatlard.pandorical.trust.TrustCommand;
import justfatlard.pandorical.trust.TrustRules;
import justfatlard.pandorical.trust.TrustScreen;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.EntityTrackingEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationNetworking;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ConfigurationTask;
import net.minecraft.server.network.ServerConfigurationPacketListenerImpl;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class Pandorical implements ModInitializer {
    public static final String MOD_ID = "pandorical";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
    /**
     * The gate, and this mod's major version: a server of protocol N serves every client of N or
     * above and turns the rest away with a message. One number, because there is nothing for a
     * second one to say. A new feature is a new channel, which an older client never registers and
     * so never receives, and a changed payload is a new channel beside the old one; neither refuses
     * anybody, so neither moves this.
     *
     * <p>Raise it only to drop a channel already in players' hands, which is the one change that
     * makes an existing client useless, and raise the major version in the same breath.
     */
    public static final int PROTOCOL_VERSION = 15;

    public static String modVersion() {
        return FabricLoader.getInstance()
            .getModContainer(MOD_ID)
            .map(container -> container.getMetadata().getVersion().getFriendlyString())
            .orElse("unknown");
    }

    public static final List<String> SERVER_CAPABILITIES = Capabilities.SERVER;

    /** Enough to show a pattern, few enough that a client cannot fill the log with them. */
    private static final int NOT_UNDERSTOOD_PER_PLAYER = 64;

    private static final Map<UUID, Set<String>> notUnderstood = new ConcurrentHashMap<>();

    /**
     * Players whose config-phase sync completed; JOIN consumes the entry. A stale id from a
     * connection that never joined is harmless. Must not double as the repeat-ack guard, which
     * is per connection: keyed on the player, one dead connection blocks every later join.
     */
    private static final Set<UUID> configPhaseSyncedPlayers = ConcurrentHashMap.newKeySet();

    // Keyed on the Connection, which outlives its configuration listener into play: the
    // configuration DISCONNECT does not fire on the hand-off, so JOIN removes the entry, as the
    // connection arrives in play. Held strongly, and removed only on that DISCONNECT, every
    // connection ever configured stayed here, and with it its server: a test client kept all 43 of
    // its test worlds, and a live server one connection per join. Weak, and cleared as the server
    // stops, only as a backstop. Removed at JOIN, a connection sent back into configuration may ack
    // again, as its new configuration task needs.
    private static final Set<Connection> ackedConfigConnections =
        java.util.Collections.synchronizedSet(java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>()));

    /** How many fake players Fabric holds, each with its level: none once a server has stopped. @hidden For tests. */
    public static int fakePlayerCount() {
        return justfatlard.pandorical.mixin.FakePlayerMapAccessor.pandorical$fakePlayers().size();
    }

    /** @hidden For tests. */
    public static int ackedConfigConnectionCount() {
        return ackedConfigConnections.size();
    }

    private static Connection connectionOf(net.minecraft.server.network.ServerCommonPacketListenerImpl handler) {
        return ((ServerCommonConnectionAccessor) handler).pandorical$connection();
    }

    @SuppressWarnings("unchecked")
    public static final MenuType<PandoricalMenu> MENU_TYPE = (MenuType<PandoricalMenu>) Registry.register(
        BuiltInRegistries.MENU,
        Identifier.fromNamespaceAndPath(MOD_ID, "container"),
        new MenuType<>(PandoricalMenu::new, FeatureFlags.VANILLA_SET)
    );


    @Override
    public void onInitialize() {
        DiagnosticMixinPlugin.reportUnmatched();
        // First, so the settings exist however far the rest of init gets.
        SettingsApi.Group settings = PandoricalApi.settings().serverGroup(MOD_ID, "Pandorical");
        // In sections by what they are about, each folded, so the page reads as a list of topics;
        // a number that only matters with a switch on is greyed while it is off.
        settings.section("Players and requests", "Pointing at things, requests between players, and what everyone may do unless set otherwise", true);
        justfatlard.pandorical.point.Pointing.register(settings);
        settings.number("requestSeconds", "Requests between players last, seconds",
                justfatlard.pandorical.rules.WorldRules.FEWEST_REQUEST_SECONDS, justfatlard.pandorical.rules.WorldRules.MOST_REQUEST_SECONDS, 10,
                justfatlard.pandorical.rules.WorldRules.DEFAULT_REQUEST_SECONDS)
            .describe("A teleport, a follow or any other request a mod sends, before it withdraws itself")
            .backedBy(player -> justfatlard.pandorical.rules.WorldRules.requestSeconds(player.level().getServer()),
                (player, seconds) -> justfatlard.pandorical.rules.WorldRules.chooseRequestSeconds(player.level().getServer(), seconds));
        // Trust's defaults, for the three that are Pandorical's; PvP's is the pvp gamerule. Per
        // player, on the trust page: /pandorical trust.
        for (Trust what : new Trust[] {Trust.FIRE, Trust.EXPLOSIVES, Trust.ANIMALS}) {
            settings.toggle("trust." + what.id(), "Everyone may: " + what.description.toLowerCase(java.util.Locale.ROOT), true)
                .describe("Unless set otherwise for a player, on the page /pandorical trust opens")
                .backedBy(player -> TrustBook.get(player.level().getServer()).byDefault(what),
                    (player, on) -> TrustBook.get(player.level().getServer()).chooseDefault(what, on));
        }

        settings.section("Sleeping", "Sleeping through the night faster instead of skipping it", true);
        var sleepSpeedsNight = settings.toggle("sleepSpeedsNight", "Sleeping speeds the night up instead of skipping it", false)
            .describe("The more players asleep the faster; a thunderstorm is still slept through the vanilla way")
            .backedBy(player -> justfatlard.pandorical.sleep.SleepSpeed.enabled(player.level().getServer()),
                (player, on) -> justfatlard.pandorical.sleep.SleepSpeed.choose(player.level().getServer(), on));
        settings.number("sleepSpeed", "How many times faster the night runs with everyone asleep",
                2, justfatlard.pandorical.sleep.SleepSpeed.MOST_FASTEST, 2, justfatlard.pandorical.sleep.SleepSpeed.DEFAULT_FASTEST)
            .describe("With some players asleep it runs part of the way there")
            .enabledWhen(sleepSpeedsNight, true)
            .backedBy(player -> justfatlard.pandorical.sleep.SleepSpeed.fastest(player.level().getServer()),
                (player, fastest) -> justfatlard.pandorical.sleep.SleepSpeed.chooseFastest(player.level().getServer(), fastest));
        // Its finer choices just after, under a heading of their own, from a fresh handle so the
        // heading takes nothing declared above.
        justfatlard.pandorical.sleep.SleepSettings.declare(PandoricalApi.settings().serverGroup(MOD_ID, "Pandorical"));
        settings.section("Portals", "Where portals lead, and seeing through them", true);
        settings.toggle("pairNetherPortals", "Nether portals go back the way they came", false)
            .describe("Each portal remembers the one its first traveller came out of, both ways round")
            .backedBy(player -> PortalPairing.enabled(player.level().getServer()),
                (player, on) -> PortalPairing.choose(player.level().getServer(), on));
        settings.toggle("endReturn", "The End's exit portal goes back the way you came", false)
            .describe("Out beside the End portal you came in by, not at your bed; to your bed if that portal is gone")
            .backedBy(player -> justfatlard.pandorical.portal.EndReturn.enabled(player.level().getServer()),
                (player, on) -> justfatlard.pandorical.portal.EndReturn.choose(player.level().getServer(), on));
        settings.toggle("immersivePortals", "Portals show what is past them, and you step through", false)
            .describe("The far side shows through the swirl, and a portal takes half a second, not four")
            .backedBy(player -> ImmersivePortals.enabled(player.level().getServer()),
                (player, on) -> ImmersivePortals.choose(player.level().getServer(), on));
        settings.section("Items and XP", "How dropped items and XP orbs merge, how far off they are seen, and XP from mobs nobody killed", true);
        settings.number("itemMergeRadius", "Dropped stacks merge this far apart, in tenths of a block",
                DropsPolicy.VANILLA_MERGE_TENTHS, DropsPolicy.MOST_MERGE_TENTHS, 5, DropsPolicy.VANILLA_MERGE_TENTHS)
            .describe("5 is vanilla's. Stacks never merge through a block, or past a full stack")
            .backedBy(player -> DropsPolicy.mergeRadius(player.level().getServer()),
                (player, tenths) -> DropsPolicy.chooseMergeRadius(player.level().getServer(), tenths));
        settings.number("itemMergeVerticalRadius", "And this far above and below, in tenths of a block",
                0, DropsPolicy.MOST_MERGE_TENTHS, 5, 0)
            .describe("0 is vanilla's, level with the stack only")
            .backedBy(player -> DropsPolicy.verticalTenths(player.level().getServer()),
                (player, tenths) -> DropsPolicy.chooseVerticalTenths(player.level().getServer(), tenths));
        settings.toggle("itemsMergeOnDrop", "Dropped stacks merge the moment they land", false)
            .describe("Rather than on their next look round, so a broken chest's contents arrive already in stacks")
            .backedBy(player -> DropsPolicy.mergeOnDrop(player.level().getServer()),
                (player, on) -> DropsPolicy.chooseMergeOnDrop(player.level().getServer(), on));
        settings.strings("itemsNeverMerge", "Items that never merge", 128, java.util.List.of())
            .describe("Item ids, or #tags of items or blocks; the tag #pandorical:drops_never_merge counts too")
            .check(justfatlard.pandorical.rules.ItemList::problem)
            .backedBy(player -> DropsPolicy.neverList(player.level().getServer()),
                (player, entries) -> DropsPolicy.chooseNeverList(player.level().getServer(), entries));
        settings.strings("itemsMergeFromAfar", "Only these merge from further than vanilla", 128, java.util.List.of())
            .describe("Item ids, or #tags of items or blocks; empty lets everything merge as far as set above")
            .check(justfatlard.pandorical.rules.ItemList::problem)
            .backedBy(player -> DropsPolicy.afarList(player.level().getServer()),
                (player, entries) -> DropsPolicy.chooseAfarList(player.level().getServer(), entries));
        settings.number("itemTrackingRange", "Players see dropped items and XP orbs this far off, in blocks",
                0, DropsPolicy.MOST_TRACKING_BLOCKS, 8, 0)
            .describe("0 is vanilla's 96. A change reaches the items and orbs tracked after it")
            .backedBy(player -> DropsPolicy.trackingRange(player.level().getServer()),
                (player, blocks) -> DropsPolicy.chooseTrackingRange(player.level().getServer(), blocks));
        settings.toggle("clumpExperience", "XP orbs clump and are taken at once", false)
            .describe("Nearby orbs of any value merge into one, and a touch takes all of it")
            .backedBy(player -> DropsPolicy.clumping(player.level().getServer()),
                (player, on) -> DropsPolicy.chooseClumping(player.level().getServer(), on));
        var unattendedKillXp = settings.toggle("unattendedKillXp", "Mobs dying on their own drop XP", false)
            .describe("To a fall, lava, a golem or a trapdoor: a share of what a player's kill would drop")
            .backedBy(player -> justfatlard.pandorical.rules.WorldRules.unattendedKillXp(player.level().getServer()),
                (player, on) -> justfatlard.pandorical.rules.WorldRules.chooseUnattendedKillXp(player.level().getServer(), on));
        settings.number("unattendedKillPercent", "Of a player kill's XP, percent", 0, 100, 5,
                justfatlard.pandorical.rules.WorldRules.DEFAULT_UNATTENDED_PERCENT)
            .enabledWhen(unattendedKillXp, true)
            .backedBy(player -> justfatlard.pandorical.rules.WorldRules.unattendedPercent(player.level().getServer()),
                (player, percent) -> justfatlard.pandorical.rules.WorldRules.chooseUnattendedPercent(player.level().getServer(), percent));
        settings.section("Anvils", "Whether an anvil turns down work as Too Expensive", true);
        settings.toggle("tooExpensive", "Anvils refuse work as Too Expensive", true)
            .describe("Work of 40 levels or more. Off, it is done at its full price, which still climbs with every job. Without Pandorical a player still reads Too Expensive! there, but can take the result")
            .backedBy(player -> justfatlard.pandorical.rules.WorldRules.tooExpensive(player.level().getServer()),
                (player, on) -> justfatlard.pandorical.rules.WorldRules.chooseTooExpensive(player.level().getServer(), on));
        settings.section("Rain growth", "Crops in the rain", true);
        var rainGrowth = settings.toggle("rainGrowth", "Rain grows crops", false)
            .describe("A crop under open sky in the rain grows faster; light and moisture still decide")
            .backedBy(player -> justfatlard.pandorical.rules.WorldRules.rainGrowth(player.level().getServer()),
                (player, on) -> justfatlard.pandorical.rules.WorldRules.chooseRainGrowth(player.level().getServer(), on));
        settings.number("rainGrowthTicks", "Extra chances to grow in the rain", 0, justfatlard.pandorical.rules.WorldRules.MOST_RAIN_TICKS, 1,
                justfatlard.pandorical.rules.WorldRules.DEFAULT_RAIN_TICKS)
            .describe("1 grows crops twice as fast as dry weather does, 8 nine times as fast")
            .enabledWhen(rainGrowth, true)
            .backedBy(player -> justfatlard.pandorical.rules.WorldRules.rainTicks(player.level().getServer()),
                (player, ticks) -> justfatlard.pandorical.rules.WorldRules.chooseRainTicks(player.level().getServer(), ticks));
        settings.section("Hats", "Wearing anything on the head", true);
        var wearAnything = settings.toggle("wearAnything", "Anything can be worn on the head", false)
            .describe("A block, a tool, a fish: put in the helmet slot, swapped on with /hat, used on an armour stand's head, or dispensed onto a bare head; an anvil gives it a helmet's enchantments")
            .backedBy(player -> justfatlard.pandorical.rules.WorldRules.wearAnything(player.level().getServer()),
                (player, on) -> justfatlard.pandorical.rules.WorldRules.chooseWearAnything(player.level().getServer(), on));
        var hatListNames = new java.util.LinkedHashMap<String, String>();
        hatListNames.put("blocks", "What may not be worn");
        hatListNames.put("allows", "The only things that may be worn");
        settings.choice("hatListAllows", "The hat list names", hatListNames, "blocks")
            .describe("With what may not be worn, an empty list lets anything on the head")
            .enabledWhen(wearAnything, true)
            .backedBy(player -> justfatlard.pandorical.rules.WorldRules.hatListAllows(player.level().getServer()) ? "allows" : "blocks",
                (player, mode) -> justfatlard.pandorical.rules.WorldRules.chooseHatListAllows(player.level().getServer(), mode.equals("allows")));
        settings.strings("hatList", "Hat list", 128, java.util.List.of())
            .describe("Item ids, or #tags of items or blocks, such as #minecraft:wool")
            .enabledWhen(wearAnything, true)
            .check(justfatlard.pandorical.rules.ItemList::problem)
            .backedBy(player -> justfatlard.pandorical.rules.WorldRules.hatList(player.level().getServer()),
                (player, entries) -> justfatlard.pandorical.rules.WorldRules.chooseHatList(player.level().getServer(), entries));
        settings.toggle("hatShiftClick", "Shift-clicking puts it on the head", false)
            .describe("Shift-clicking something that may be worn sends it to a bare head, the way it sends a helmet")
            .enabledWhen(wearAnything, true)
            .backedBy(player -> justfatlard.pandorical.rules.WorldRules.hatShiftClick(player.level().getServer()),
                (player, on) -> justfatlard.pandorical.rules.WorldRules.chooseHatShiftClick(player.level().getServer(), on));
        settings.toggle("hatMobs", "Mobs wear what they pick up", false)
            .describe("A mob that picks up loot puts something that may be worn on its bare head rather than in its hand")
            .enabledWhen(wearAnything, true)
            .backedBy(player -> justfatlard.pandorical.rules.WorldRules.hatMobs(player.level().getServer()),
                (player, on) -> justfatlard.pandorical.rules.WorldRules.chooseHatMobs(player.level().getServer(), on));
        PandoricalApi.settings().group(MOD_ID, "Pandorical")
            .toggle("showOnMaps", "Show me on maps", true)
            .describe("Where you are and where your home is, on the minimap, the web map and any other map")
            .backedBy(justfatlard.pandorical.maps.MapVisibility::shown, justfatlard.pandorical.maps.MapVisibility::show);
        // Dreams last, in their own section; each dream's own settings join it as it registers.
        justfatlard.pandorical.dream.Dreams.INSTANCE.declare(PandoricalApi.settings().serverGroup(MOD_ID, "Pandorical"));

        // Dedicated server only: on a client this would filter every namespace.
        if (FabricLoader.getInstance().getEnvironmentType() == EnvType.SERVER) {
            autoRegisterServerOnlyNamespaces();
            PandoricalApi.contentRegistry().autoScanAllModAssets();
        }

        registerPayloads();
        registerConfigPhase();
        registerServerHandlers();
        registerStructureTracking();
        justfatlard.pandorical.sleep.SleepSpeed.register();
        justfatlard.pandorical.realm.Visits.register();
        justfatlard.pandorical.sail.WayHome.register();
        justfatlard.pandorical.dream.Dreams.register();
        justfatlard.pandorical.push.StructurePresence.register();
        justfatlard.pandorical.push.AmbienceZones.register();
        justfatlard.pandorical.push.AmbienceMoods.register();
        justfatlard.pandorical.push.FarWarnings.register();
        justfatlard.pandorical.push.ShapedSounds.register();
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STARTED.register(DropsPolicy::takeGetItTogetherSettings);
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STARTED.register(DropsPolicy::takeDropStackerSettings);
        FarSides.register();
        justfatlard.pandorical.entitykind.EntityKinds.registerCheck();
        justfatlard.pandorical.npc.Npcs.register();

        LOGGER.info("Pandorical initialized — protocol v{}, server-only namespaces: {}",
            PROTOCOL_VERSION,
            ContentRegistry.getServerOnlyNamespaces());
    }


    private static final Set<String> SYSTEM_MOD_PREFIXES = Set.of(
        "java", "minecraft", "fabricloader", "fabric-api", "fabric-",
        "mixinextras"
    );

    private void autoRegisterServerOnlyNamespaces() {
        var contentApi = PandoricalApi.content();
        var loader = FabricLoader.getInstance();

        for (var mod : loader.getAllMods()) {
            String modId = mod.getMetadata().getId();
            if (isSystemMod(modId)) continue;
            contentApi.registerServerOnlyNamespace(modId);
        }
    }

    private boolean isSystemMod(String modId) {
        for (String prefix : SYSTEM_MOD_PREFIXES) {
            if (modId.equals(prefix) || modId.startsWith(prefix + "-")) {
                return true;
            }
        }
        return false;
    }

    public static AbstractContainerMenu createMenu(int syncId, Inventory playerInventory,
                                                    Container serverContainer, Set<Integer> readOnlySlots,
                                                    OpenScreenS2C screenDef,
                                                    Runnable slotChangeCallback, Runnable removedCallback) {
        PandoricalMenu menu = new PandoricalMenu(MENU_TYPE, syncId, playerInventory,
            serverContainer, readOnlySlots, screenDef);
        menu.setSlotChangeCallback(slotChangeCallback);
        menu.setRemovedCallback(removedCallback);
        return menu;
    }

    private void registerPayloads() {
        PayloadTypeRegistry.clientboundConfiguration().register(SyncContentConfigS2C.TYPE, SyncContentConfigS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundConfiguration().register(
            justfatlard.pandorical.protocol.SyncContentConfigV2S2C.TYPE,
            justfatlard.pandorical.protocol.SyncContentConfigV2S2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundConfiguration().register(
            justfatlard.pandorical.protocol.EntityKindsConfigS2C.TYPE,
            justfatlard.pandorical.protocol.EntityKindsConfigS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundConfiguration().register(
            justfatlard.pandorical.protocol.CreativePlacementsConfigS2C.TYPE,
            justfatlard.pandorical.protocol.CreativePlacementsConfigS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundConfiguration().register(
            justfatlard.pandorical.protocol.BlockSoundsConfigS2C.TYPE,
            justfatlard.pandorical.protocol.BlockSoundsConfigS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundConfiguration().register(
            justfatlard.pandorical.protocol.BlockSkyConfigS2C.TYPE,
            justfatlard.pandorical.protocol.BlockSkyConfigS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundConfiguration().register(
            justfatlard.pandorical.protocol.EntityBodiesConfigS2C.TYPE,
            justfatlard.pandorical.protocol.EntityBodiesConfigS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundConfiguration().register(SyncAssetsConfigS2C.TYPE, SyncAssetsConfigS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundConfiguration().register(AssetsOfferConfigS2C.TYPE, AssetsOfferConfigS2C.STREAM_CODEC);
        PayloadTypeRegistry.serverboundConfiguration().register(AssetsWantConfigC2S.TYPE, AssetsWantConfigC2S.STREAM_CODEC);
        PayloadTypeRegistry.clientboundConfiguration().register(PlayerInventoryRegistrationsS2C.TYPE, PlayerInventoryRegistrationsS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundConfiguration().register(
            RequirementS2C.TYPE,
            RequirementS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundConfiguration().register(
            InventoryButtonsS2C.TYPE,
            InventoryButtonsS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundConfiguration().register(
            justfatlard.pandorical.protocol.InventoryButtonNamesS2C.TYPE,
            justfatlard.pandorical.protocol.InventoryButtonNamesS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundConfiguration().register(BlockTintsConfigS2C.TYPE, BlockTintsConfigS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundConfiguration().register(
            KeepsakesAskConfigS2C.TYPE,
            KeepsakesAskConfigS2C.STREAM_CODEC);
        PayloadTypeRegistry.serverboundConfiguration().register(ContentReadyConfigC2S.TYPE, ContentReadyConfigC2S.STREAM_CODEC);
        PayloadTypeRegistry.serverboundConfiguration().register(
            KeepsakesConfigC2S.TYPE,
            KeepsakesConfigC2S.STREAM_CODEC);

        PayloadTypeRegistry.clientboundPlay().register(HelloS2C.TYPE, HelloS2C.STREAM_CODEC);
        PictureRegistry.register();
        justfatlard.pandorical.entitymodel.EntityModelRegistry.register();
        justfatlard.pandorical.entitymodel.EntityDisguises.register();
        justfatlard.pandorical.body.Bodies.register();
        justfatlard.pandorical.screenfile.ScreenFiles.register();
        justfatlard.pandorical.capture.Captures.register();
        MapReliefRegistry.register();
        justfatlard.pandorical.maps.MapMarkers.register();
        PayloadTypeRegistry.clientboundPlay().register(
            KeepsakeStoreS2C.TYPE,
            KeepsakeStoreS2C.STREAM_CODEC);
        // Also in play, so a switch button can change face while the inventory is open.
        PayloadTypeRegistry.clientboundPlay().register(
            InventoryButtonsS2C.TYPE,
            InventoryButtonsS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
            justfatlard.pandorical.protocol.InventoryButtonNamesS2C.TYPE,
            justfatlard.pandorical.protocol.InventoryButtonNamesS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
            BlockTintPositionsS2C.TYPE,
            BlockTintPositionsS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
            BlockMarksS2C.TYPE,
            BlockMarksS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
            justfatlard.pandorical.protocol.BlockMarksV2S2C.TYPE,
            justfatlard.pandorical.protocol.BlockMarksV2S2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
            justfatlard.pandorical.protocol.BlockMarksV3S2C.TYPE,
            justfatlard.pandorical.protocol.BlockMarksV3S2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
            BannerDecalsS2C.TYPE,
            BannerDecalsS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
            ClientSettingS2C.TYPE,
            ClientSettingS2C.STREAM_CODEC);
        // Large: a screen can carry a mod's readme.
        PayloadTypeRegistry.clientboundPlay().registerLarge(OpenScreenS2C.TYPE, OpenScreenS2C.STREAM_CODEC, 1048576);
        PayloadTypeRegistry.clientboundPlay().register(UpdateScreenS2C.TYPE, UpdateScreenS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(CloseScreenS2C.TYPE, CloseScreenS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ShowHudS2C.TYPE, ShowHudS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(UpdateHudS2C.TYPE, UpdateHudS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(HideHudS2C.TYPE, HideHudS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(SetVanillaHudElementsS2C.TYPE, SetVanillaHudElementsS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(SyncContentS2C.TYPE, SyncContentS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
            justfatlard.pandorical.protocol.SyncContentV2S2C.TYPE,
            justfatlard.pandorical.protocol.SyncContentV2S2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(SyncAssetsS2C.TYPE, SyncAssetsS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(CameraHintS2C.TYPE, CameraHintS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(justfatlard.pandorical.protocol.AmbienceValueS2C.TYPE, justfatlard.pandorical.protocol.AmbienceValueS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(justfatlard.pandorical.protocol.FarSoundS2C.TYPE, justfatlard.pandorical.protocol.FarSoundS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(justfatlard.pandorical.protocol.ShapedSoundS2C.TYPE, justfatlard.pandorical.protocol.ShapedSoundS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(justfatlard.pandorical.protocol.ShapedSoundToS2C.TYPE, justfatlard.pandorical.protocol.ShapedSoundToS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(justfatlard.pandorical.protocol.HushScreenS2C.TYPE, justfatlard.pandorical.protocol.HushScreenS2C.STREAM_CODEC);
        // Otherwise the playing table only grows, and all of it is re-sent to every joiner.
        ServerEntityEvents.ENTITY_UNLOAD.register(
            (entity, level) -> {
                PlayingAnimations.forget(entity);
                justfatlard.pandorical.push.DisplaySpins.forget(entity);
                justfatlard.pandorical.push.EntityOrientations.forget(entity);
            });

        PayloadTypeRegistry.clientboundPlay().register(
            MountPolicyS2C.TYPE,
            MountPolicyS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
            ImmersivePortalsS2C.TYPE,
            ImmersivePortalsS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
            PortalViewS2C.TYPE,
            PortalViewS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
            PlayAnimationS2C.TYPE,
            PlayAnimationS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
            justfatlard.pandorical.protocol.PlayAnimationV2S2C.TYPE,
            justfatlard.pandorical.protocol.PlayAnimationV2S2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
            justfatlard.pandorical.protocol.DisplaySpinS2C.TYPE,
            justfatlard.pandorical.protocol.DisplaySpinS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
            justfatlard.pandorical.protocol.EntityOrientationS2C.TYPE,
            justfatlard.pandorical.protocol.EntityOrientationS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
            justfatlard.pandorical.protocol.SwingStylesS2C.TYPE,
            justfatlard.pandorical.protocol.SwingStylesS2C.STREAM_CODEC);
        justfatlard.pandorical.push.SwingStyles.register();
        PayloadTypeRegistry.clientboundPlay().register(
            RenderPolicyS2C.TYPE,
            RenderPolicyS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().registerLarge(
            SkinOverrideS2C.TYPE,
            SkinOverrideS2C.STREAM_CODEC, 1048576);
        PayloadTypeRegistry.clientboundPlay().register(EntityRenderersS2C.TYPE, EntityRenderersS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(SpawnStructureS2C.TYPE, SpawnStructureS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(UpdateStructurePoseS2C.TYPE, UpdateStructurePoseS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(UpdateStructureBlocksS2C.TYPE, UpdateStructureBlocksS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(SetStructureVisibleS2C.TYPE, SetStructureVisibleS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(SetStructureWalkableS2C.TYPE, SetStructureWalkableS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
            justfatlard.pandorical.protocol.SetStructureDryS2C.TYPE,
            justfatlard.pandorical.protocol.SetStructureDryS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
            justfatlard.pandorical.protocol.StandsOnStructureS2C.TYPE,
            justfatlard.pandorical.protocol.StandsOnStructureS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
            justfatlard.pandorical.protocol.SetStructureScaleS2C.TYPE,
            justfatlard.pandorical.protocol.SetStructureScaleS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
            justfatlard.pandorical.protocol.SetStructureTextureSpanS2C.TYPE,
            justfatlard.pandorical.protocol.SetStructureTextureSpanS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
            justfatlard.pandorical.protocol.SetStructureSignsS2C.TYPE,
            justfatlard.pandorical.protocol.SetStructureSignsS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
            justfatlard.pandorical.protocol.SetStructureDrawingsS2C.TYPE,
            justfatlard.pandorical.protocol.SetStructureDrawingsS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
            justfatlard.pandorical.protocol.SetStructureDrawingsV2S2C.TYPE,
            justfatlard.pandorical.protocol.SetStructureDrawingsV2S2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(DespawnStructureS2C.TYPE, DespawnStructureS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
            justfatlard.pandorical.protocol.BlockShapesS2C.TYPE,
            justfatlard.pandorical.protocol.BlockShapesS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
            justfatlard.pandorical.protocol.BlockShapesV2S2C.TYPE,
            justfatlard.pandorical.protocol.BlockShapesV2S2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
            justfatlard.pandorical.protocol.CellDesignsS2C.TYPE,
            justfatlard.pandorical.protocol.CellDesignsS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
            justfatlard.pandorical.protocol.BlockCellsS2C.TYPE,
            justfatlard.pandorical.protocol.BlockCellsS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
            justfatlard.pandorical.protocol.BlockMaterialsS2C.TYPE,
            justfatlard.pandorical.protocol.BlockMaterialsS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(EntityOverlayS2C.TYPE, EntityOverlayS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(justfatlard.pandorical.protocol.EntityHeadRingS2C.TYPE,
            justfatlard.pandorical.protocol.EntityHeadRingS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
            justfatlard.pandorical.protocol.MapTileS2C.TYPE,
            justfatlard.pandorical.protocol.MapTileS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
            justfatlard.pandorical.protocol.MenuButtonsS2C.TYPE,
            justfatlard.pandorical.protocol.MenuButtonsS2C.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(
            justfatlard.pandorical.protocol.MenuButtonC2S.TYPE,
            justfatlard.pandorical.protocol.MenuButtonC2S.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
            ChestOverlayS2C.TYPE,
            ChestOverlayS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(KeybindDeclarationsS2C.TYPE, KeybindDeclarationsS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
            KeybindDefaultsS2C.TYPE, KeybindDefaultsS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
            KeybindRebindS2C.TYPE,
            KeybindRebindS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
            justfatlard.pandorical.protocol.ActionMenusS2C.TYPE,
            justfatlard.pandorical.protocol.ActionMenusS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
            justfatlard.pandorical.protocol.ClientModToggleS2C.TYPE,
            justfatlard.pandorical.protocol.ClientModToggleS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
            justfatlard.pandorical.protocol.AddToMenuS2C.TYPE,
            justfatlard.pandorical.protocol.AddToMenuS2C.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(
            justfatlard.pandorical.protocol.ClientModFilesC2S.TYPE,
            justfatlard.pandorical.protocol.ClientModFilesC2S.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(
            justfatlard.pandorical.protocol.ClientModAboutC2S.TYPE,
            justfatlard.pandorical.protocol.ClientModAboutC2S.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
            justfatlard.pandorical.protocol.OpenLinkS2C.TYPE,
            justfatlard.pandorical.protocol.OpenLinkS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
            justfatlard.pandorical.protocol.OpenModsFolderS2C.TYPE,
            justfatlard.pandorical.protocol.OpenModsFolderS2C.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
            justfatlard.pandorical.protocol.ModIconS2C.TYPE,
            justfatlard.pandorical.protocol.ModIconS2C.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(
            justfatlard.pandorical.protocol.ClientConfigurableC2S.TYPE,
            justfatlard.pandorical.protocol.ClientConfigurableC2S.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
            justfatlard.pandorical.protocol.OpenModConfigS2C.TYPE,
            justfatlard.pandorical.protocol.OpenModConfigS2C.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(
            justfatlard.pandorical.protocol.SettingPreviewsC2S.TYPE,
            justfatlard.pandorical.protocol.SettingPreviewsC2S.STREAM_CODEC);

        PayloadTypeRegistry.serverboundPlay().register(HelloC2S.TYPE, HelloC2S.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(
            justfatlard.pandorical.protocol.UseStructureC2S.TYPE,
            justfatlard.pandorical.protocol.UseStructureC2S.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(
            justfatlard.pandorical.protocol.StandOnStructureC2S.TYPE,
            justfatlard.pandorical.protocol.StandOnStructureC2S.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(ScreenActionC2S.TYPE, ScreenActionC2S.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(ContentReadyC2S.TYPE, ContentReadyC2S.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(
            justfatlard.pandorical.protocol.NotUnderstoodC2S.TYPE,
            justfatlard.pandorical.protocol.NotUnderstoodC2S.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(KeyPressC2S.TYPE, KeyPressC2S.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(
            KeybindBindingsC2S.TYPE,
            KeybindBindingsC2S.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(
            KeyReleaseC2S.TYPE, KeyReleaseC2S.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(
            InventoryButtonC2S.TYPE,
            InventoryButtonC2S.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(
            OpenSettingsC2S.TYPE,
            OpenSettingsC2S.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(
            ClientSettingsC2S.TYPE,
            ClientSettingsC2S.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(
            justfatlard.pandorical.protocol.ClientSettings2C2S.TYPE,
            justfatlard.pandorical.protocol.ClientSettings2C2S.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(
            justfatlard.pandorical.protocol.ClientSettingRefusedC2S.TYPE,
            justfatlard.pandorical.protocol.ClientSettingRefusedC2S.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(
            ViewportC2S.TYPE,
            ViewportC2S.STREAM_CODEC);
    }

    private void registerConfigPhase() {
        ServerConfigurationNetworking.registerGlobalReceiver(
            KeepsakesConfigC2S.TYPE, (payload, context) -> {
                var handler = context.packetListener();
                context.server().execute(() ->
                    Keepsakes.INSTANCE.answered(handler, payload));
            });
        ServerConfigurationConnectionEvents.CONFIGURE.register((handler, server) -> {
            Keepsakes.INSTANCE.begin(handler);
            if (Keepsakes.INSTANCE.askable(handler)) {
                handler.addTask(new Keepsakes.Task());
            }
        });

        ServerConfigurationNetworking.registerGlobalReceiver(AssetsWantConfigC2S.TYPE, (payload, context) -> {
            var handler = context.packetListener();
            context.server().execute(() -> PandoricalSyncTask.answered(handler, payload.want()));
        });

        ServerConfigurationNetworking.registerGlobalReceiver(ContentReadyConfigC2S.TYPE, (payload, context) -> {
            var handler = context.packetListener();

            // completeTask starts vanilla's SynchronizeRegistriesTask, which reads server
            // registries, so this runs on the server thread.
            context.server().execute(() -> {
                var profile = handler.getOwner();

                // Only the first ack on this connection may complete the task; a second throws,
                // uncaught, on the server thread. Keyed on the connection, not the player: a
                // reconnect is a new connection with its own task to complete.
                if (!ackedConfigConnections.add(connectionOf(handler))) {
                    LOGGER.debug("Ignoring repeat config-phase ack from {}",
                        profile != null ? profile.name() : "(unknown profile)");
                    return;
                }
                if (profile != null) configPhaseSyncedPlayers.add(profile.id());
                ConfigPatience.end(handler, ((ServerCommonConnectionAccessor) handler).pandorical$connection());
                LOGGER.info("Client {} completed config-phase content sync",
                    profile != null ? profile.name() : "(unknown profile)");

                // Not before the ack: a tint naming a block the client has not registered yet
                // is dropped.
                sendConfigPhaseBlockTints(handler);

                try {
                    handler.completeTask(PandoricalSyncTask.TYPE);
                } catch (IllegalStateException e) {
                    LOGGER.warn("Could not complete config-phase task: {}", e.getMessage());
                }
            });
        });

        // Leave configPhaseSyncedPlayers alone: this may also fire on the hand-off into play,
        // before JOIN reads it.
        ServerConfigurationConnectionEvents.DISCONNECT.register((handler, server) -> {
            ackedConfigConnections.remove(connectionOf(handler));
            ConfigPatience.forget(handler);
            PandoricalSyncTask.forget(handler);
        });
        // Instead, an ack whose connection never reached play is let go as that player next connects.
        ServerConfigurationConnectionEvents.BEFORE_CONFIGURE.register((handler, server) -> {
            var profile = handler.getOwner();
            if (profile != null) configPhaseSyncedPlayers.remove(profile.id());
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> ConfigPatience.expire());
        ServerTickEvents.END_SERVER_TICK.register(justfatlard.pandorical.notice.Notices::tick);
        ServerTickEvents.END_SERVER_TICK.register(Arrivals::tick);
        justfatlard.pandorical.notice.Notices.register();
        justfatlard.pandorical.changelog.Changelog.register();
        justfatlard.pandorical.brief.Brief.register();
        justfatlard.pandorical.house.House.register();
        // Pandorical's own overview and news are in pandorical.changelog.json beside the other
        // mods' - the same file, read the same way. A feature whose author reaches past it for
        // something more convenient is a feature nobody else should be asked to use.

        ServerConfigurationConnectionEvents.BEFORE_CONFIGURE.register((handler, server) -> {
            if (!agreeOnVersion(handler)) return;

            if (ServerConfigurationNetworking.canSend(handler, SyncContentConfigS2C.TYPE)) {
                // Before play: the client builds InventoryMenu on entry, and the slot counts
                // must already agree.
                sendConfigPhaseInventoryRegistrations(handler);

                var contentRegistry = PandoricalApi.contentRegistry();
                if (contentRegistry.hasContent()) {
                    try {
                        var blocks = contentRegistry.buildBlockEntries();
                        var items = contentRegistry.buildItemEntries();
                        var assets = contentRegistry.buildConfigAssets();
                        var entityTypes = contentRegistry.buildEntityTypeEntries();
                        var blockEntityTypes = contentRegistry.buildBlockEntityTypeEntries();
                        var villagerProfessions = contentRegistry.buildVillagerProfessionEntries();
                        var poiTypes = contentRegistry.buildPoiTypeEntries();
                        var menuTypes = contentRegistry.buildMenuTypeEntries();
                        var recipeBookCategories = contentRegistry.buildRecipeBookCategoryEntries();
                        // Content must reach the client before the registry sync that assigns
                        // its ids. The queue is still empty at BEFORE_CONFIGURE; inserting at
                        // the front keeps the order if vanilla ever fills it earlier.
                        // Recorded now, by profile: entities are paired with the player before the
                        // play handshake, and must already know whether this client can read them.
                        boolean tellsKinds = ServerConfigurationNetworking.canSend(handler,
                            justfatlard.pandorical.protocol.EntityKindsConfigS2C.TYPE);
                        boolean tellsBodies = ServerConfigurationNetworking.canSend(handler,
                            justfatlard.pandorical.protocol.EntityBodiesConfigS2C.TYPE);
                        if (handler.getOwner() != null) {
                            justfatlard.pandorical.entitykind.EntityKinds.understood(handler.getOwner().id(),
                                tellsKinds, tellsBodies);
                        }
                        boolean packed = ServerConfigurationNetworking.canSend(handler,
                            justfatlard.pandorical.protocol.SyncContentConfigV2S2C.TYPE);
                        // Where the server's tabs put each synced item, for a client that can read it;
                        // one that cannot goes on guessing a tab from the item's name
                        justfatlard.pandorical.protocol.CreativePlacementsConfigS2C placements = null;
                        if (ServerConfigurationNetworking.canSend(handler, justfatlard.pandorical.protocol.CreativePlacementsConfigS2C.TYPE)) {
                            var synced = new java.util.HashSet<String>();
                            for (var item : items) synced.add(item.id());
                            placements = new justfatlard.pandorical.protocol.CreativePlacementsConfigS2C(
                                justfatlard.pandorical.content.CreativePlacements.fromServer(server, synced));
                        }
                        // What each block really sounds like where its stand-in would not, ahead of
                        // the content its stand-ins are built from; a client that cannot read it keeps
                        // its bases' sounds
                        if (ServerConfigurationNetworking.canSend(handler, justfatlard.pandorical.protocol.BlockSoundsConfigS2C.TYPE)) {
                            var sounds = contentRegistry.buildBlockSounds();
                            if (!sounds.isEmpty()) {
                                ServerConfigurationNetworking.send(handler,
                                    new justfatlard.pandorical.protocol.BlockSoundsConfigS2C(sounds));
                            }
                        }
                        if (ServerConfigurationNetworking.canSend(handler, justfatlard.pandorical.protocol.BlockSkyConfigS2C.TYPE)
                                && !contentRegistry.skyThrough().isEmpty()) {
                            ServerConfigurationNetworking.send(handler,
                                new justfatlard.pandorical.protocol.BlockSkyConfigS2C(contentRegistry.skyThrough()));
                        }
                        var task = new PandoricalSyncTask(handler, packed, blocks, items, assets,
                            entityTypes, blockEntityTypes, villagerProfessions,
                            poiTypes, menuTypes, recipeBookCategories, contentRegistry.railsSolid(),
                            tellsKinds && justfatlard.pandorical.entitykind.EntityKinds.any()
                                ? justfatlard.pandorical.entitykind.EntityKinds.payload() : null,
                            tellsBodies && justfatlard.pandorical.entitykind.EntityKinds.anyBodies()
                                ? justfatlard.pandorical.entitykind.EntityKinds.bodiesPayload() : null,
                            placements);
                        try {
                            var field = ServerConfigurationPacketListenerImpl.class
                                .getDeclaredField("configurationTasks");
                            field.setAccessible(true);
                            @SuppressWarnings("unchecked")
                            var queue = (Queue<ConfigurationTask>) field.get(handler);
                            var newQueue = new ArrayDeque<ConfigurationTask>();
                            newQueue.add(task);
                            newQueue.addAll(queue);
                            queue.clear();
                            queue.addAll(newQueue);
                        } catch (Exception e) {
                            LOGGER.warn("Failed to insert task at front of queue, using addTask", e);
                            handler.addTask(task);
                        }
                        LOGGER.info("Added PandoricalSyncTask for config phase ({} blocks, {} items)",
                            blocks.size(), items.size());
                        ConfigPatience.begin(handler,
                            ((ServerCommonConnectionAccessor) handler).pandorical$connection());
                    } catch (IOException e) {
                        LOGGER.error("Failed to build config-phase asset chunks", e);
                    }
                }
            } else {
                LOGGER.debug("Client does not support config-phase content sync — will use play-phase fallback");
            }
        });
        justfatlard.pandorical.login.ClientKinds.register();
        justfatlard.pandorical.form.Forms.register();
        justfatlard.pandorical.actions.QuickActions.register();
    }

    private void registerServerHandlers() {
        ServerPlayNetworking.registerGlobalReceiver(HelloC2S.TYPE, (payload, context) -> {
            context.server().execute(() -> {
                var player = context.player();

                if (payload.protocolVersion() < PROTOCOL_VERSION) {
                    // The client refuses itself during configuration; this catches one that did not.
                    LOGGER.warn("Player {} speaks Pandorical protocol v{}, older than this server's v{}",
                        player.getName().getString(), payload.protocolVersion(), PROTOCOL_VERSION);
                    player.connection.disconnect(Component.literal(
                        "This server needs Pandorical " + modVersion() + " or newer."));
                    return;
                }

                PandoricalApi.registerPlayerCapabilities(
                    player.getUUID(),
                    new HashSet<>(payload.capabilities())
                );
                justfatlard.pandorical.settings.ClientVersions.hello(player, payload.protocolVersion());
                LOGGER.debug("Player {} capabilities: {}", player.getName().getString(), payload.capabilities());

                var contentRegistry = PandoricalApi.contentRegistry();
                if (contentRegistry.hasContent()
                        && PandoricalApi.hasCapability(player, Capabilities.CONTENT)
                        && !PandoricalApi.isContentReady(player)
                        && PandoricalApi.beginContentSync(player.getUUID())) {
                    contentRegistry.syncContentTo(player);
                }

                sendEntityRenderers(player);
                // Tracking starts before this handshake completes, so state sent to tracked
                // entities so far has to be replayed.
                PandoricalApi.entityOverlaysImpl().handlePlayerReady(player);
                justfatlard.pandorical.push.HeadRings.INSTANCE.handlePlayerReady(player);
                PandoricalApi.keybindsImpl().handlePlayerReady(player);

                SkinOverrides.sendAllTo(player);
                DeclaredRenderPolicy.sendTo(player);
                PlayingAnimations.sendAllTo(player);
                justfatlard.pandorical.push.DisplaySpins.sendAllTo(player);
                justfatlard.pandorical.push.EntityOrientations.sendAllTo(player);
                justfatlard.pandorical.push.SwingStyles.sendTo(player);
                DeclaredMountPolicy.sendTo(player);
                ImmersivePortals.sendTo(player);

                // Last, and after the mods have finished announcing themselves: what these have
                // to say is about all of them. Held back if something is gating play - see
                // Arrivals - so the menus and the brief do not land on somebody still at a
                // password prompt.
                Arrivals.arrived(player);

                PandoricalApi.firePlayerReady(player);
            });
        });

        // The first login would otherwise pack the content on its own network thread and wait for it.
        ServerLifecycleEvents.SERVER_STARTED.register(server ->
            Thread.ofPlatform().daemon().name("pandorical-pack-content").start(() -> {
                try {
                    PandoricalApi.contentRegistry().buildBlockEntries();
                    PandoricalApi.contentRegistry().buildConfigAssets();
                } catch (Exception e) {
                    LOGGER.debug("Packing the content ahead failed; the first login packs it", e);
                }
            }));
        // Singleplayer runs each world on a new server in this same JVM, and its entities are not
        // unloaded as its levels close: whatever holds one holds the whole finished world.
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            clearOnStop("mod commands", ModCommands::forget);
            clearOnStop("block entries", PandoricalApi.contentRegistry()::forgetBlockEntries);
            clearOnStop("block marks", PandoricalApi.blockMarksImpl()::clear);
            clearOnStop("block shapes", justfatlard.pandorical.push.BlockShapes.INSTANCE::clear);
            clearOnStop("block cells", justfatlard.pandorical.push.BlockCells.INSTANCE::clear);
            clearOnStop("block materials", justfatlard.pandorical.push.BlockMaterials.INSTANCE::clear);
            clearOnStop("structures", PandoricalApi.structuresImpl()::clear);
            clearOnStop("pictures", PictureRegistry.INSTANCE::forgetAll);
            clearOnStop("display spins", justfatlard.pandorical.push.DisplaySpins::forgetAll);
            clearOnStop("animations", PlayingAnimations::forgetAll);
            clearOnStop("orientations", justfatlard.pandorical.push.EntityOrientations::forgetAll);
            clearOnStop("entity models", justfatlard.pandorical.entitymodel.EntityModelRegistry.INSTANCE::forgetAll);
            clearOnStop("disguises", justfatlard.pandorical.entitymodel.EntityDisguises.INSTANCE::forgetAll);
            clearOnStop("entity overlays", PandoricalApi.entityOverlaysImpl()::forgetAll);
            clearOnStop("head rings", justfatlard.pandorical.push.HeadRings.INSTANCE::forgetAll);
            clearOnStop("map reliefs", MapReliefRegistry.INSTANCE::forgetAll);
            clearOnStop("config acks", ackedConfigConnections::clear);
            clearOnStop("fake players", () -> justfatlard.pandorical.mixin.FakePlayerMapAccessor.pandorical$fakePlayers().clear());
        });
        ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resources, success) -> {
            ModCommands.forget();
            PandoricalApi.contentRegistry().forgetBlockEntries();
        });
        ServerPlayNetworking.registerGlobalReceiver(
            KeybindBindingsC2S.TYPE, (payload, context) -> {
                context.player().level().getServer().execute(() ->
                    PandoricalApi.keybindsImpl().handleBindings(context.player(), payload.keys()));
            });
        ServerPlayNetworking.registerGlobalReceiver(KeyPressC2S.TYPE, (payload, context) -> {
            context.server().execute(() -> unlessLockedOut(context.player(), () ->
                PandoricalApi.keybindsImpl().handleKeyPress(context.player(), payload.slot())));
        });
        ServerPlayNetworking.registerGlobalReceiver(
            KeyReleaseC2S.TYPE, (payload, context) -> {
                context.server().execute(() -> unlessLockedOut(context.player(), () ->
                    PandoricalApi.keybindsImpl().handleKeyRelease(context.player(), payload.slot())));
            });

        ServerPlayNetworking.registerGlobalReceiver(
            InventoryButtonC2S.TYPE, (payload, context) -> {
                context.server().execute(() -> unlessLockedOut(context.player(), () -> PandoricalApi.playerInventoryImpl()
                    .handleButton(context.player(), payload.namespace(), payload.id())));
            });
        ServerPlayNetworking.registerGlobalReceiver(
            justfatlard.pandorical.protocol.MenuButtonC2S.TYPE, (payload, context) ->
                context.server().execute(() -> justfatlard.pandorical.menu.MenuButtons.INSTANCE.pressed(context.player(), payload)));

        ServerPlayNetworking.registerGlobalReceiver(
            OpenSettingsC2S.TYPE, (payload, context) -> {
                context.server().execute(() -> unlessLockedOut(context.player(), () -> PandoricalApi.settings().open(context.player())));
            });
        ServerPlayNetworking.registerGlobalReceiver(
            ClientSettingsC2S.TYPE, (payload, context) -> {
                context.server().execute(() ->
                    ClientMods.declare(context.player(), payload));
            });
        ServerPlayNetworking.registerGlobalReceiver(
            justfatlard.pandorical.protocol.ClientSettings2C2S.TYPE, (payload, context) -> {
                context.server().execute(() ->
                    ClientMods.declare(context.player(), payload.mods()));
            });
        ServerPlayNetworking.registerGlobalReceiver(
            justfatlard.pandorical.protocol.ClientSettingRefusedC2S.TYPE, (payload, context) -> {
                context.server().execute(() ->
                    ClientMods.refused(context.player(), payload));
            });
        ServerPlayNetworking.registerGlobalReceiver(
            justfatlard.pandorical.protocol.ClientModFilesC2S.TYPE, (payload, context) -> {
                context.server().execute(() ->
                    ClientMods.declareFiles(context.player(), payload));
            });
        ServerPlayNetworking.registerGlobalReceiver(
            justfatlard.pandorical.protocol.ClientModAboutC2S.TYPE, (payload, context) -> {
                context.server().execute(() ->
                    ClientMods.declareAbout(context.player(), payload));
            });
        ServerPlayNetworking.registerGlobalReceiver(
            justfatlard.pandorical.protocol.ClientConfigurableC2S.TYPE, (payload, context) -> {
                context.server().execute(() ->
                    ClientMods.declareConfigurable(context.player(), payload));
            });
        ServerPlayNetworking.registerGlobalReceiver(
            justfatlard.pandorical.protocol.SettingPreviewsC2S.TYPE, (payload, context) -> {
                context.server().execute(() ->
                    ClientMods.declarePreviews(context.player(), payload));
            });
        ServerPlayNetworking.registerGlobalReceiver(
            justfatlard.pandorical.protocol.NotUnderstoodC2S.TYPE, (payload, context) -> {
                context.server().execute(() -> {
                    var player = context.player();
                    // A report is a courtesy from the client, so it is capped like any other thing
                    // a client can say as often as it likes.
                    Set<String> said = notUnderstood.computeIfAbsent(player.getUUID(),
                        uuid -> ConcurrentHashMap.newKeySet());
                    if (said.size() >= NOT_UNDERSTOOD_PER_PLAYER
                            || !said.add(payload.kind() + '\u0000' + payload.value())) {
                        return;
                    }
                    PandoricalApi.reportNotUnderstood(player, payload.kind(), payload.value());
                });
            });

        ServerPlayNetworking.registerGlobalReceiver(
            ViewportC2S.TYPE, (payload, context) -> {
                context.server().execute(() ->
                    Viewports.declare(context.player(), payload));
            });
        ServerTickEvents.END_SERVER_TICK.register(justfatlard.pandorical.point.Pointing::tick);
        CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) ->
            dispatcher.register(net.minecraft.commands.Commands.literal("point").executes(context -> {
                justfatlard.pandorical.point.Pointing.point(context.getSource().getPlayerOrException());
                return 1;
            })));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            justfatlard.pandorical.point.Pointing.forget(handler.player.getUUID());
            ClientMods.forget(handler.player);
            Viewports.forget(handler.player);
            justfatlard.pandorical.structure.StructureRegistry.INSTANCE.forgetStander(handler.player);
            justfatlard.pandorical.push.BlockCells.INSTANCE.forget(handler.player);
            notUnderstood.remove(handler.player.getUUID());
        });

        PandoricalApi.settingsImpl().init();
        PandoricalApi.onPlayerReady(player -> PandoricalApi.blockMarksImpl().sendAll(player));
        ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register(
            (player, origin, destination) -> PandoricalApi.blockMarksImpl().sendAll(player));
        PandoricalApi.onPlayerReady(player -> justfatlard.pandorical.push.BlockShapes.INSTANCE.sendAll(player));
        ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register(
            (player, origin, destination) -> justfatlard.pandorical.push.BlockShapes.INSTANCE.sendAll(player));
        PandoricalApi.onPlayerReady(player -> justfatlard.pandorical.push.BlockCells.INSTANCE.sendAll(player));
        ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register(
            (player, origin, destination) -> justfatlard.pandorical.push.BlockCells.INSTANCE.sendAll(player));
        PandoricalApi.onPlayerReady(player -> justfatlard.pandorical.push.BlockMaterials.INSTANCE.sendAll(player));
        ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register(
            (player, origin, destination) -> justfatlard.pandorical.push.BlockMaterials.INSTANCE.sendAll(player));
        CommandRegistrationCallback.EVENT.register(
            (dispatcher, registry, environment) ->
                SettingsCommand.register(dispatcher, PandoricalApi.settingsImpl()));
        CommandRegistrationCallback.EVENT.register(
            (dispatcher, registry, environment) -> TrustCommand.register(dispatcher));
        CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) ->
            justfatlard.pandorical.settings.ClientVersions.register(dispatcher));
        CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) ->
            justfatlard.pandorical.rules.HatCommand.register(dispatcher));
        CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) -> ModCommands.remember(dispatcher));
        TrustRules.register();
        TrustScreen.register();

        ServerPlayNetworking.registerGlobalReceiver(justfatlard.pandorical.protocol.UseStructureC2S.TYPE,
            (payload, context) -> context.server().execute(() -> unlessLockedOut(context.player(), () ->
                justfatlard.pandorical.structure.StructureRegistry.INSTANCE.use(context.player(), payload.structureId(),
                    new justfatlard.pandorical.api.RelPos(payload.x(), payload.y(), payload.z())))));
        ServerPlayNetworking.registerGlobalReceiver(justfatlard.pandorical.protocol.StandOnStructureC2S.TYPE,
            (payload, context) -> context.server().execute(() -> unlessLockedOut(context.player(), () ->
                justfatlard.pandorical.structure.StructureRegistry.INSTANCE.stand(context.player(), payload.structureId(),
                    new net.minecraft.world.phys.Vec3(payload.x(), payload.y(), payload.z())))));
        ServerPlayNetworking.registerGlobalReceiver(ScreenActionC2S.TYPE, (payload, context) -> {
            context.server().execute(() -> {
                PandoricalApi.screensImpl().handleAction(context.player(), payload);
            });
        });

        ServerPlayNetworking.registerGlobalReceiver(ContentReadyC2S.TYPE, (payload, context) -> {
            context.server().execute(() -> {
                var player = context.player();
                if (PandoricalApi.isContentReady(player)) {
                    LOGGER.debug("Player {} sent play-phase ContentReady but was already ready from config phase",
                        player.getName().getString());
                    return;
                }
                PandoricalApi.markContentReady(player.getUUID());
                LOGGER.info("Player {} content ready (play-phase fallback)", player.getName().getString());
            });
        });

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            // Out of configuration: the ack guard has done its work for this connection.
            ackedConfigConnections.remove(connectionOf(handler));
            sender.sendPacket(new HelloS2C(PROTOCOL_VERSION, SERVER_CAPABILITIES));
            // Channels are agreed in the configuration phase, so this is already true or false.
            if (!ServerPlayNetworking.canSend(handler.getPlayer(), HelloS2C.TYPE)) {
                justfatlard.pandorical.login.ClientKinds.joined(handler.getPlayer().getUUID());
                justfatlard.pandorical.settings.ClientVersions.vanilla(handler.getPlayer());
                // No handshake is coming, so this is as ready as they get: the brief and what's
                // new reach them as chat lines that open forms.
                Arrivals.arrived(handler.getPlayer());
            }

            // Capabilities wait for HelloC2S: until the handshake the client cannot decode full
            // component data.
            var player = handler.getPlayer();
            if (configPhaseSyncedPlayers.remove(player.getGameProfile().id())) {
                PandoricalApi.markContentReady(player.getUUID());
                LOGGER.debug("Player {} completed config-phase sync — awaiting HelloC2S for full inventory", player.getName().getString());
            }

            // The menu's copy of the extra slots predates the player-data load; refresh it.
            PandoricalApi.playerInventoryImpl().syncMenuFromAttachment(player);
        });

        // Likewise on respawn: the new player's menu is built before Fabric copies the attachment
        // over, which it does from an AFTER_RESPAWN listener in the default phase.
        ServerPlayerEvents.AFTER_RESPAWN.addPhaseOrdering(
            Event.DEFAULT_PHASE, PlayerInventoryApi.RESPAWN_PHASE);
        ServerPlayerEvents.AFTER_RESPAWN.register(PlayerInventoryApi.RESPAWN_PHASE,
            (oldPlayer, newPlayer, alive) ->
                PandoricalApi.playerInventoryImpl().syncMenuFromAttachment(newPlayer));

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            ackedConfigConnections.remove(connectionOf(handler));
            PandoricalApi.removePlayer(handler.getPlayer().getUUID());
            justfatlard.pandorical.entitykind.EntityKinds.forget(handler.getPlayer().getUUID());
            justfatlard.pandorical.settings.ClientVersions.forget(handler.getPlayer().getUUID());
            SkinOverrides.forget(handler.getPlayer().getUUID());
            Keepsakes.INSTANCE.forget(handler);
            PandoricalApi.settingsImpl().forget(handler.getPlayer().getUUID());
            justfatlard.pandorical.notice.Notices.forget(handler.getPlayer());
            justfatlard.pandorical.changelog.Changelog.forget(handler.getPlayer());
            Arrivals.forget(handler.getPlayer());
        });
    }

    /**
     * Turns away, with the version to install, a client whose Pandorical is too old to read what
     * is about to be sent. A client without Pandorical passes untouched.
     *
     * @return false if the client was turned away and nothing more should be sent to it
     */
    private static boolean agreeOnVersion(
            ServerConfigurationPacketListenerImpl handler) {
        if (!ServerConfigurationNetworking.canSend(handler, SyncContentConfigS2C.TYPE)) return true;

        if (ServerConfigurationNetworking.canSend(handler,
                RequirementS2C.TYPE)) {
            ServerConfigurationNetworking.send(handler,
                new RequirementS2C(
                    PROTOCOL_VERSION, PROTOCOL_VERSION, modVersion()));
            return true;
        }

        // A client that cannot receive RequirementS2C predates the current content format.
        String needed = modVersion();
        LOGGER.warn("Refused a client running a Pandorical older than {}: it cannot read this"
            + " server's content format", needed);
        handler.disconnect(Component.literal(
            "Your Pandorical is out of date.\n\n"
            + "This server needs Pandorical " + needed + " or newer.\n"
            + "Replace the pandorical jar in your mods folder and reconnect."));
        return false;
    }

    private static void sendConfigPhaseInventoryRegistrations(
            ServerConfigurationPacketListenerImpl handler) {
        List<PlayerInventoryApi.SlotRegistration> regs = PandoricalApi.playerInventoryImpl().getRegistrations();
        if (regs.isEmpty()) return;

        List<PlayerInventoryRegistrationsS2C.SlotGroup> groups = new ArrayList<>();
        for (PlayerInventoryApi.SlotRegistration reg : regs) {
            List<PlayerInventoryRegistrationsS2C.SlotPosition> positions = new ArrayList<>();
            for (PlayerInventoryApi.SlotEntry entry : reg.slots()) {
                positions.add(new PlayerInventoryRegistrationsS2C.SlotPosition(
                    entry.slotIndex(), entry.screenX(), entry.screenY(), entry.backgroundSprite()));
            }
            groups.add(new PlayerInventoryRegistrationsS2C.SlotGroup(
                reg.namespace().toString(), positions));
        }

        ServerConfigurationNetworking.send(handler, new PlayerInventoryRegistrationsS2C(groups));

        var buttons = PandoricalApi.playerInventoryImpl().declaredButtons();
        if (!buttons.isEmpty() && ServerConfigurationNetworking.canSend(
                handler, InventoryButtonsS2C.TYPE)) {
            ServerConfigurationNetworking.send(handler,
                new InventoryButtonsS2C(buttons));
        }
        var buttonNames = PandoricalApi.playerInventoryImpl().namesFor(null);
        if (!buttonNames.isEmpty() && ServerConfigurationNetworking.canSend(
                handler, justfatlard.pandorical.protocol.InventoryButtonNamesS2C.TYPE)) {
            ServerConfigurationNetworking.send(handler,
                new justfatlard.pandorical.protocol.InventoryButtonNamesS2C(buttonNames));
        }
        LOGGER.debug("Sent {} extra inventory slot group(s) during config phase", groups.size());
    }

    private static void sendConfigPhaseBlockTints(
            ServerConfigurationPacketListenerImpl handler) {
        var impl = PandoricalApi.blockTintsImpl();
        if (!impl.hasEntries()) return;
        ServerConfigurationNetworking.send(handler, impl.buildPacket());
        LOGGER.debug("Sent {} block tint group(s) during config phase", impl.buildPacket().entries().size());
    }

    private void registerStructureTracking() {
        EntityTrackingEvents.START_TRACKING.register(
            (entity, player) -> {
                PandoricalApi.structuresImpl().handleStartTracking(entity, player);
                PandoricalApi.entityOverlaysImpl().handleStartTracking(entity, player);
                justfatlard.pandorical.push.HeadRings.INSTANCE.handleStartTracking(entity, player);
                PlayingAnimations.handleStartTracking(entity, player);
                justfatlard.pandorical.push.DisplaySpins.handleStartTracking(entity, player);
                justfatlard.pandorical.push.EntityOrientations.handleStartTracking(entity, player);
            });
        EntityTrackingEvents.STOP_TRACKING.register(
            (entity, player) -> PandoricalApi.structuresImpl().handleStopTracking(entity, player));
        // Overlay state does not persist; the owning mod sets it again on load.
        ServerEntityEvents.ENTITY_UNLOAD.register(
            (entity, world) -> {
                PandoricalApi.entityOverlaysImpl().handleEntityUnload(entity);
                justfatlard.pandorical.push.HeadRings.INSTANCE.handleEntityUnload(entity);
            });
    }

    /** One clear as the server stops: one that throws is logged, not let skip every clear after it. */
    private static void clearOnStop(String what, Runnable clear) {
        try {
            clear.run();
        } catch (RuntimeException e) {
            LOGGER.error("Clearing {} as the server stopped failed", what, e);
        }
    }

    private static void sendEntityRenderers(ServerPlayer player) {
        Map<String, String> renderers = EntityRendererRegistry.getAll();
        if (renderers.isEmpty()) return;

        ServerPlayNetworking.send(player, new EntityRenderersS2C(new HashMap<>(renderers)));
        LOGGER.debug("Sent {} entity renderer mapping(s) to {}", renderers.size(), player.getName().getString());
    }

    /** For what a player does through Pandorical, as against what their game says of itself. */
    private static void unlessLockedOut(net.minecraft.server.level.ServerPlayer player, Runnable act) {
        if (!PandoricalApi.isLockedOut(player)) act.run();
    }
}
