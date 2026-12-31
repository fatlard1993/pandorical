package justfatlard.pandorical.api;

import justfatlard.pandorical.capture.Captures;
import justfatlard.pandorical.content.ContentRegistry;
import justfatlard.pandorical.drops.DropsPolicy;
import justfatlard.pandorical.hud.HudRegistry;
import justfatlard.pandorical.keybind.KeybindPool;
import justfatlard.pandorical.login.ClientKinds;
import justfatlard.pandorical.login.Keepsakes;
import justfatlard.pandorical.maprelief.MapReliefRegistry;
import justfatlard.pandorical.picture.PictureRegistry;
import justfatlard.pandorical.portal.PortalPairing;
import justfatlard.pandorical.push.BannerDecals;
import justfatlard.pandorical.push.BlockMarks;
import justfatlard.pandorical.push.BlockTints;
import justfatlard.pandorical.push.CameraHints;
import justfatlard.pandorical.push.ChestOverlays;
import justfatlard.pandorical.push.DeclaredMountPolicy;
import justfatlard.pandorical.push.DeclaredRenderPolicy;
import justfatlard.pandorical.push.EntityOverlays;
import justfatlard.pandorical.push.PlayingAnimations;
import justfatlard.pandorical.push.SkinOverrides;
import justfatlard.pandorical.screen.ScreenRegistry;
import justfatlard.pandorical.Pandorical;
import justfatlard.pandorical.settings.SettingsRegistry;
import justfatlard.pandorical.structure.StructureRegistry;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * Start here: each accessor returns one feature's API.
 *
 * <p>Guard a send with {@link #isAvailable(ServerPlayer)}, or with
 * {@link #hasCapability(ServerPlayer, String)} for a single feature; a vanilla client has neither.
 * Do per-player setup in {@link #onPlayerReady}, not Fabric's JOIN.
 */
public final class PandoricalApi {
    private PandoricalApi() {}

    private static final ScreenRegistry SCREENS = ScreenRegistry.INSTANCE;
    private static final HudRegistry HUD = HudRegistry.INSTANCE;
    private static final ContentRegistry CONTENT = new ContentRegistry();
    private static final CameraHints CAMERA = CameraHints.INSTANCE;
    private static final SkinOverrides SKINS = SkinOverrides.INSTANCE;
    private static final DeclaredRenderPolicy RENDER = DeclaredRenderPolicy.INSTANCE;
    private static final PlayingAnimations ANIMATIONS = PlayingAnimations.INSTANCE;
    private static final DeclaredMountPolicy MOUNTS = DeclaredMountPolicy.INSTANCE;
    private static final PortalPairing PORTALS = PortalPairing.INSTANCE;
    private static final DropsPolicy DROPS = DropsPolicy.INSTANCE;
    private static final PlayerInventoryApiImpl PLAYER_INVENTORY = new PlayerInventoryApiImpl();
    private static final BlockTints BLOCK_TINTS = BlockTints.INSTANCE;
    private static final StructureRegistry STRUCTURES = StructureRegistry.INSTANCE;
    private static final EntityOverlays ENTITY_OVERLAYS = EntityOverlays.INSTANCE;
    private static final ChestOverlays CHEST_OVERLAYS = ChestOverlays.INSTANCE;
    private static final KeybindPool KEYBINDS = KeybindPool.INSTANCE;

    private static final Map<UUID, Set<String>> playerCapabilities = new ConcurrentHashMap<>();
    private static final Set<UUID> contentReadyPlayers = ConcurrentHashMap.newKeySet();
    private static final Set<UUID> contentSyncStarted = ConcurrentHashMap.newKeySet();
    private static final List<Consumer<ServerPlayer>> playerReadyListeners = new CopyOnWriteArrayList<>();

    private static final BannerDecals BANNER_DECALS = BannerDecals.INSTANCE;
    private static final BlockMarks BLOCK_MARKS = BlockMarks.INSTANCE;
    private static final SettingsRegistry SETTINGS = new SettingsRegistry();

    /**
     * Always true: without Pandorical this class is not there to ask, so declare
     * {@code "pandorical"} in {@code fabric.mod.json}'s depends.
     */
    public static boolean isAvailable() { return true; }

    /** Whether the player has completed the Pandorical handshake; false for vanilla clients. */
    public static boolean isAvailable(ServerPlayer player) {
        return playerCapabilities.containsKey(player.getUUID());
    }

    /**
     * Whether the player's client declared the capability. False for every player for a string
     * not in {@link Capabilities#CLIENT}, a misspelt one included.
     */
    public static boolean hasCapability(ServerPlayer player, String capability) {
        if (Capabilities.isServerOnly(capability)) {
            // Always false, and silently so until now: a guard written this way never opens.
            if (warnedServerOnly.add(capability)) {
                Pandorical.LOGGER.warn("hasCapability(player, \"{}\") is false for every player: that string is"
                    + " what a server announces about itself, not something a client declares.", capability);
            }
            return false;
        }
        Set<String> caps = playerCapabilities.get(player.getUUID());
        return caps != null && caps.contains(capability);
    }

    private static final Set<String> warnedServerOnly = ConcurrentHashMap.newKeySet();

    /** Whether the client has loaded synced content, or has none to load. */
    public static boolean isContentReady(ServerPlayer player) {
        if (!isAvailable(player)) return false;
        if (!CONTENT.hasContent()) return true;
        return contentReadyPlayers.contains(player.getUUID());
    }

    /**
     * Say when a player is not free to play yet, so that what can wait, waits.
     *
     * <p>For a mod that gates play: a pen at the spawn until a password is said, a rules screen,
     * anything a player is held behind. Pandorical's own arrival offers - the brief, what changed
     * since last time, the action menus - are held back for as long as any registered test says
     * this player is held, and delivered the moment none of them do.
     *
     * <p>{@link #onPlayerReady} is a different moment: it means the client has finished its
     * handshake, not that the player is free. A mod can want both.
     *
     * <pre>{@code
     * PandoricalApi.heldWhile(Gate::isWaiting);
     * }</pre>
     */
    public static void heldWhile(java.util.function.Predicate<ServerPlayer> held) {
        if (held != null) heldTests.add(held);
    }

    private static final List<java.util.function.Predicate<ServerPlayer>> heldTests =
        new CopyOnWriteArrayList<>();

    /**
     * Say when a player has not shown who they are yet, so that nothing their game sends is acted on.
     *
     * <p>For a password at the door of an offline-mode server, where a name is a claim: until it is
     * answered, whoever has joined as an operator has an operator's permissions. While any registered
     * test says so, Pandorical ignores this player's keys, inventory buttons, mods menu, and presses
     * on any screen but one opened for them while they were locked out, which is how the door's own
     * password box still works.
     *
     * <p>Not {@link #heldWhile}, which a classroom or a jail says of players it knows, and whose keys
     * and menus go on working. A gate says both. New in 15.63.
     */
    public static void lockedOutWhile(java.util.function.Predicate<ServerPlayer> lockedOut) {
        if (lockedOut != null) lockedOutTests.add(lockedOut);
    }

    private static final List<java.util.function.Predicate<ServerPlayer>> lockedOutTests =
        new CopyOnWriteArrayList<>();

    /** Whether this player has yet to show who they are. A test that throws counts as yes. */
    public static boolean isLockedOut(ServerPlayer player) {
        for (var test : lockedOutTests) {
            try {
                if (test.test(player)) return true;
            } catch (RuntimeException e) {
                Pandorical.LOGGER.error("[pandorical] a locked-out test threw; treating {} as locked out",
                    player.getName().getString(), e);
                return true;
            }
        }
        return false;
    }

    /** Whether anything is holding this player short of play. */
    public static boolean isHeld(ServerPlayer player) {
        for (var test : heldTests) {
            try {
                if (test.test(player)) return true;
            } catch (RuntimeException e) {
                // A mod's own test throwing is not a reason to strand a player at the gate.
                Pandorical.LOGGER.warn("[pandorical] a held-while test threw; treating as free", e);
            }
        }
        return false;
    }

    /**
     * Whether this player is closed off from the rest of the server where they are now: held short
     * of play ({@link #isHeld}), or standing in a {@link RealmApi.Trait#SEALED} realm. Nothing is to
     * be sent to them or taken from them, and nobody is to reach them or be reached by them: no
     * mail, trade, teleport request or ride.
     *
     * <p>Held counts as well as sealed because a gate's pen need not be a realm at all: spawn-lock
     * can keep its pen at the world spawn as easily as in its sealed lobby. Pandorical does not
     * enforce either; a mod that sends, trades or carries asks here. A mod with exceptions of its
     * own (an arena's post that never leaves the arena) asks {@link #isHeld} and the realm itself.
     * A question about a world rather than a player is {@code realms().has(level, SEALED)}.
     * New in 15.47.
     */
    public static boolean isClosed(ServerPlayer player) {
        if (player == null) return false;
        return isHeld(player) || realms().has(player.level(), RealmApi.Trait.SEALED);
    }

    /**
     * Runs once per session, when the player's handshake has registered their capabilities and
     * content sync is underway: the place to restate per-player state. Fabric's JOIN fires before
     * the handshake, so a capability-gated call there silently sends nothing.
     */
    public static void onPlayerReady(Consumer<ServerPlayer> listener) {
        playerReadyListeners.add(listener);
    }

    /**
     * Gives a player's richer ambience a number to listen to, read by a strand as
     * {@code value("name")}: how corrupted the land around them is, how near something is. Name it
     * by your mod, {@code "mymod:corruption"}; zero takes it away, and leaving the server clears
     * them all. A client without Pandorical, or with its ambience off, is sent nothing or ignores it.
     *
     * <pre>{@code
     * PandoricalApi.setAmbience(player, "festering-portal:corruption", 0.6F);
     * }</pre>
     */
    public static void setAmbience(ServerPlayer player, String name, float value) {
        if (player == null || name == null) return;
        if (net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(player, justfatlard.pandorical.protocol.AmbienceValueS2C.TYPE)) {
            net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(player, new justfatlard.pandorical.protocol.AmbienceValueS2C(name, value));
        }
    }

    /**
     * Puts one of the richer ambience's shared moods on a player: a named set of the server rules
     * {@code <source>|hush}, {@code <source>|play:<strand>} and {@code <source>|mute:<strand>}, sent
     * under your source name and taking back whatever mood that source set before. Pandorical ships
     * {@code calm}, {@code tense}, {@code stormy} and {@code silent} (a bare name is Pandorical's);
     * a mod or datapack adds its own as {@code data/<namespace>/ambience_mood/<name>.json}.
     * {@code null} takes the source's mood away. False for a mood no datapack defines, which sets
     * nothing and takes the source's last mood away.
     *
     * <pre>{@code
     * PandoricalApi.setMood(player, "pvp-dimensions", "tense");
     * }</pre>
     */
    public static boolean setMood(ServerPlayer player, String source, @org.jspecify.annotations.Nullable String mood) {
        if (player == null || source == null) return false;
        return justfatlard.pandorical.push.AmbienceMoods.set(player, source, mood);
    }

    /**
     * Every mood the server's datapacks define, by id, with its label, hush and strands: for a
     * screen that offers them. {@link #moodValues} is what one would send.
     */
    public static Map<net.minecraft.resources.Identifier, AmbienceMood> moods() {
        return justfatlard.pandorical.push.AmbienceMoods.all();
    }

    /**
     * The values a mood sends under a source, {@code source|hush} and the rest, for a mod that keeps
     * its own record of what it told each player; empty for no such mood.
     */
    public static Map<String, Float> moodValues(String source, String mood) {
        var found = justfatlard.pandorical.push.AmbienceMoods.find(mood);
        return found == null ? Map.of() : found.values(source);
    }

    /**
     * Lets players too far off for the game to send a real sound hear it anyway, late and dull from
     * its direction, as a far-off sound is: those between {@code from} and {@code reach} blocks of
     * it, in its level, with Pandorical and its ambience on. For something that really happened
     * there: an explosion, a horn, a mod's own great noise. Pandorical sends explosions and raid
     * horns itself.
     *
     * <pre>{@code
     * PandoricalApi.playFar(level, pos, Identifier.withDefaultNamespace("entity.generic.explode"), 1.0F, 64, 256);
     * }</pre>
     */
    public static void playFar(net.minecraft.server.level.ServerLevel level, net.minecraft.world.phys.Vec3 at,
                               net.minecraft.resources.Identifier sound, float loudness, double from, double reach) {
        if (level == null || at == null || sound == null) return;
        var payload = new justfatlard.pandorical.protocol.FarSoundS2C(sound, at.x, at.y, at.z, loudness);
        for (ServerPlayer player : level.players()) {
            double distance = player.position().distanceTo(at);
            if (distance < from || distance > reach) continue;
            if (net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(player, justfatlard.pandorical.protocol.FarSoundS2C.TYPE)) {
                net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(player, payload);
            }
        }
    }

    /**
     * Plays a shaped sound at a spot to every player in the level within {@code range} blocks (up to
     * 256): the whole shape on a Pandorical client, its pitch from 0.1 to 6 and its treble, bass,
     * start, length, swell, fade, motion and layers as {@link ShapedSound} gives them, fading to
     * nothing at {@code range}. Any other client is sent the sound and its layers plainly, its pitch
     * held to vanilla's half to double, carried as far by volume as vanilla carries a jukebox's song.
     * In the records category on both, so the Jukebox/Note Blocks slider governs it: for music a
     * player made, not for a sound that claims something is there.
     *
     * <pre>{@code
     * PandoricalApi.playShaped(level, Vec3.atCenterOf(jukebox), ShapedSound.of(id).pitch(3.0F).length(0.2F), 64);
     * }</pre>
     */
    public static void playShaped(net.minecraft.server.level.ServerLevel level, net.minecraft.world.phys.Vec3 at,
                                  ShapedSound sound, double range) {
        justfatlard.pandorical.push.ShapedSounds.play(level, at, sound, range);
    }

    /** {@link #playShaped}, to one player only: to audition a sound, or preview music being made. */
    public static void playShapedTo(ServerPlayer player, net.minecraft.world.phys.Vec3 at, ShapedSound sound, double range) {
        justfatlard.pandorical.push.ShapedSounds.playTo(player, at, sound, range);
    }

    /**
     * Told when a player's client reports a word it could not act on: see {@link NotUnderstood}.
     * Pandorical logs every report anyway; this is for a mod that wants to do something about it.
     */
    public static void onNotUnderstood(NotUnderstood.Listener listener) {
        notUnderstoodListeners.add(listener);
    }

    /** What kind of game the player joined with. For logs and ops: see {@link ClientKind}. */
    public static ClientKind clientKind(ServerPlayer player) {
        return ClientKinds.of(player.getUUID());
    }

    /**
     * Teaches Pandorical to recognise Bedrock players, for a bridge mod that can ask Geyser or
     * Floodgate. Asked by profile id as configuration begins, before the player exists, and again
     * as they join for one it said no to then. The first ask may come on a network thread, so it
     * must answer from what it already knows and touch no world.
     */
    public static void detectBedrock(java.util.function.Predicate<UUID> isBedrock) {
        ClientKinds.addBedrockDetector(isBedrock);
    }

    /**
     * For a bridge mod: carries {@link #camera()} hints to Bedrock players, who can't take
     * Pandorical's packets. Mods keep calling {@link #camera()} and never see the difference.
     */
    public static void bridgeBedrockCamera(CameraApi camera) {
        CAMERA.bridgeBedrock(camera);
    }

    /**
     * Both of these come off the wire, so both are flattened before they reach a log line: a
     * value with newlines in it can otherwise write whole entries of its own, and an operator
     * reading the console has no way to tell those from the server's.
     */
    private static String forLog(String value) {
        if (value == null) return "null";
        String flat = value.replaceAll("[\\p{Cntrl}]", "?");
        return flat.length() <= 96 ? flat : flat.substring(0, 96) + "...";
    }

    /** @hidden */
    public static void reportNotUnderstood(ServerPlayer player, String kind, String value) {
        String why = NotUnderstood.STALE_BLOCK.equals(kind)
            ? "Their game still holds the block from before this server's mods changed; a restart of Minecraft fixes it."
            : ClientKinds.of(player.getUUID()) == ClientKind.BEDROCK
            ? "Bedrock has nothing to do it with."
            : "Their Pandorical is older than this server, or the value is wrong.";
        Pandorical.LOGGER.warn("{}'s client could not act on {} \"{}\": that feature is absent for them. {}",
            player.getName().getString(), forLog(kind), forLog(value), why);
        for (NotUnderstood.Listener listener : notUnderstoodListeners) {
            try {
                listener.accept(player, kind, value);
            } catch (Exception e) {
                Pandorical.LOGGER.error("A not-understood listener threw", e);
            }
        }
    }

    private static final List<NotUnderstood.Listener> notUnderstoodListeners = new CopyOnWriteArrayList<>();

    public static ContentApi content() { return CONTENT; }

    /**
     * Call during server-side mod initialisation, after the entity type is registered.
     *
     * @param rendererKey {@link EntityRendererRegistry#KEY_THROWN_ITEM} or
     *                    {@link EntityRendererRegistry#KEY_INVISIBLE}
     * @throws IllegalArgumentException for any other key
     */
    public static void registerEntityRenderer(EntityType<?> entityType, String rendererKey) {
        EntityRendererRegistry.register(entityType, rendererKey);
    }

    public static ScreenApi screens() { return SCREENS; }

    /** Buttons on the game's own container screens. */
    public static MenuButtonApi menuButtons() { return justfatlard.pandorical.menu.MenuButtons.INSTANCE; }

    /** Conversations: a speaker, what they say, and answers as buttons, the same screen for every one. */
    public static DialogApi dialogs() { return justfatlard.pandorical.dialog.Dialogs.INSTANCE; }

    /** The id of the Pandorical screen open for this player, or null. */
    public static String getOpenScreenId(UUID playerUuid) {
        return SCREENS.openScreenId(playerUuid);
    }

    public static HudApi hud() { return HUD; }

    public static StructureApi structures() { return STRUCTURES; }

    public static PortalApi portals() { return PORTALS; }

    public static DropsApi drops() { return DROPS; }

    public static WorldRulesApi rules() { return justfatlard.pandorical.rules.WorldRules.INSTANCE; }

    public static BlastApi blasts() { return justfatlard.pandorical.blast.BlastGuards.INSTANCE; }

    public static MapsApi maps() { return justfatlard.pandorical.maps.MapVisibility.INSTANCE; }

    public static MapReliefApi mapReliefs() { return MapReliefRegistry.INSTANCE; }

    public static PictureApi pictures() { return PictureRegistry.INSTANCE; }

    public static CaptureApi capture() { return Captures.INSTANCE; }

    public static AnimationApi animations() { return ANIMATIONS; }

    public static DisplaySpinApi displaySpins() { return justfatlard.pandorical.push.DisplaySpins.INSTANCE; }

    /** Swings drawn heavy, or any other way, for the stacks a mod names. New in 15.49. */
    public static SwingStyleApi swings() { return justfatlard.pandorical.push.SwingStyles.INSTANCE; }

    /** Entities turned any way, riders and all. New in 15.40. */
    public static EntityOrientationApi entityOrientations() { return justfatlard.pandorical.push.EntityOrientations.INSTANCE; }

    public static EntityOverlayApi entityOverlays() { return ENTITY_OVERLAYS; }

    /** A ring round the top of any creature's head, fitted to its model: a flower crown, say. New in 15.64.1. */
    public static HeadRingApi headRings() { return justfatlard.pandorical.push.HeadRings.INSTANCE; }

    /** Entities drawn with a model a mod ships, for a client that can. New in 15.16. */
    public static EntityModelApi entityModels() { return justfatlard.pandorical.entitymodel.EntityModelRegistry.INSTANCE; }

    /** Screens written as data files, which programs open with show. New in 15.45.1. */
    public static ScreenFileApi screenFiles() { return justfatlard.pandorical.screenfile.ScreenFiles.INSTANCE; }

    /** A trade screen another mod provides, for handing players things. New in 15.45.1. */
    public static TradeApi trades() { return justfatlard.pandorical.trade.Trades.INSTANCE; }

    /** Non-player characters a mod can put in the world and count on finding there. See {@link NpcApi}. New in 15.48.0. */
    public static NpcApi npcs() { return justfatlard.pandorical.npc.Npcs.INSTANCE; }

    /** Entities drawn as another kind of mob, for a client that can. New in 15.45.1. */
    public static DisguiseApi disguises() { return justfatlard.pandorical.entitymodel.EntityDisguises.INSTANCE; }

    /** A death drawn as a limp fall, and a figure drawn in place of a block, for a client that can. New in 15.61.0. */
    public static BodyApi bodies() { return justfatlard.pandorical.body.Bodies.INSTANCE; }

    public static BlockTintApi blockTints() { return BLOCK_TINTS; }

    public static BlockMarkApi blockMarks() { return BLOCK_MARKS; }

    /** Shapes set position by position; see {@link BlockShapeApi}. */
    public static BlockShapeApi blockShapes() { return justfatlard.pandorical.push.BlockShapes.INSTANCE; }

    /** Builds drawn inside blocks as part of the land; see {@link BlockCellsApi}. New in 15.63. */
    public static BlockCellsApi blockCells() { return justfatlard.pandorical.push.BlockCells.INSTANCE; }

    /** What a block sounds and crumbles like, set position by position; see {@link BlockMaterialApi}. New in 15.30. */
    public static BlockMaterialApi blockMaterials() { return justfatlard.pandorical.push.BlockMaterials.INSTANCE; }

    public static BannerDecalApi bannerDecals() { return BANNER_DECALS; }

    public static ChestOverlayApi chestOverlays() { return CHEST_OVERLAYS; }

    public static RenderApi render() { return RENDER; }

    public static CameraApi camera() { return CAMERA; }

    public static SkinApi skins() { return SKINS; }

    public static MountApi mounts() { return MOUNTS; }

    public static PlayerInventoryApi playerInventory() { return PLAYER_INVENTORY; }

    public static KeybindApi keybinds() { return KEYBINDS; }

    public static CommandHelpApi commandHelp() {
        return (command, description) ->
            justfatlard.pandorical.settings.ModCommands.describe(command, description);
    }

    public static ActionMenuApi actionMenus() {
        return justfatlard.pandorical.actions.ActionMenuRegistry.INSTANCE;
    }

    /** A button on a mod's page of the mod menu, offered by any mod. */
    public static ModPageApi modPages() {
        return justfatlard.pandorical.settings.ModPages.INSTANCE;
    }

    /** Questions put to a player out of the way of the chat they are talking in. */
    public static NoticeApi notices() {
        return justfatlard.pandorical.notice.Notices.INSTANCE;
    }

    /** What your mod changed, for the player who was not here when it changed. */
    public static ChangelogApi changelog() {
        return justfatlard.pandorical.changelog.Changelog.INSTANCE;
    }

    /** What your mod is, for somebody meeting this server for the first time. */
    public static BriefApi brief() {
        return justfatlard.pandorical.brief.Brief.INSTANCE;
    }

    public static SettingsApi settings() { return SETTINGS; }

    /**
     * A server config kept in {@code config/<modId>.json} and shown as the mod's server settings,
     * to ops. Declare once at init; read the live values with
     * {@link justfatlard.pandorical.api.config.ConfigFile#get()}, which the settings write through.
     */
    public static <T> justfatlard.pandorical.api.config.ConfigFile<T> config(String modId, String modName, Class<T> type) {
        return justfatlard.pandorical.config.ServerConfigs.bind(SETTINGS, modId, modName, type);
    }

    /** What a worker running a program (a golem, an NPC) may open or break, by its owner. */
    public static WorkRightsApi workRights() { return justfatlard.pandorical.work.WorkRights.INSTANCE; }

    /** Where a program's {@code sail to} goes: a mod with ships provides the voyages. New in 15.57. */
    public static SailingApi sailing() { return justfatlard.pandorical.sail.Sailing.INSTANCE; }

    public static TrustApi trust() { return justfatlard.pandorical.trust.TrustRules.INSTANCE; }

    public static KeepsakeApi keepsakes() { return Keepsakes.INSTANCE; }

    public static LoanApi loans() { return justfatlard.pandorical.loan.Loans.INSTANCE; }

    /** Where a teleport puts somebody down: near the spot, safe, and beside anyone already there. */
    public static LandingApi landing() { return justfatlard.pandorical.landing.Landings.INSTANCE; }

    public static SideTripApi sideTrips() { return justfatlard.pandorical.trip.SideTrips.INSTANCE; }

    /** What kind of world each dimension is: an arena, a classroom, a dream. New in 15.46. */
    public static RealmApi realms() { return justfatlard.pandorical.realm.Realms.INSTANCE; }

    /** Players held on a visit to a mod's world, the way out of it, and the edge no teleport crosses. New in 15.46. */
    public static VisitApi visits() { return justfatlard.pandorical.realm.Visits.INSTANCE; }

    /** Dreams mods add, the nightly roll for them, and waking. New in 15.46. */
    public static DreamApi dreams() { return justfatlard.pandorical.dream.Dreams.INSTANCE; }

    // --- Internal methods (used by Pandorical core, not for consuming mods) ---

    /** @hidden */
    public static void firePlayerReady(ServerPlayer player) {
        for (var listener : playerReadyListeners) listener.accept(player);
    }

    /** @hidden */
    public static void registerPlayerCapabilities(UUID playerUuid, Set<String> capabilities) {
        playerCapabilities.put(playerUuid, capabilities);
    }

    /** @hidden */
    public static void markContentReady(UUID playerUuid) {
        contentReadyPlayers.add(playerUuid);
    }

    /**
     * True once per connection, so a client re-sending HelloC2S cannot trigger the content and
     * asset rebuild again.
     * @hidden
     */
    public static boolean beginContentSync(UUID playerUuid) {
        return contentSyncStarted.add(playerUuid);
    }

    /** @hidden */
    public static void removePlayer(UUID playerUuid) {
        playerCapabilities.remove(playerUuid);
        contentReadyPlayers.remove(playerUuid);
        contentSyncStarted.remove(playerUuid);
        SCREENS.forgetPlayer(playerUuid);
        KEYBINDS.removePlayer(playerUuid);
        HUD.forgetPlayer(playerUuid);
        PLAYER_INVENTORY.forgetButtonGlyphs(playerUuid);
    }

    /** @hidden */
    public static ContentRegistry contentRegistry() { return CONTENT; }

    /** @hidden */
    public static ScreenRegistry screensImpl() { return SCREENS; }

    /** @hidden */
    public static PlayerInventoryApiImpl playerInventoryImpl() { return PLAYER_INVENTORY; }

    /** @hidden */
    public static BlockTints blockTintsImpl() { return BLOCK_TINTS; }

    /** @hidden */
    public static BlockMarks blockMarksImpl() { return BLOCK_MARKS; }

    /** @hidden */
    public static StructureRegistry structuresImpl() { return STRUCTURES; }

    /** @hidden */
    public static EntityOverlays entityOverlaysImpl() { return ENTITY_OVERLAYS; }

    /** @hidden */
    public static KeybindPool keybindsImpl() { return KEYBINDS; }

    /** @hidden */
    public static SettingsRegistry settingsImpl() { return SETTINGS; }
}
