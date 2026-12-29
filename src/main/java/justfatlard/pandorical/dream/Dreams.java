package justfatlard.pandorical.dream;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import justfatlard.pandorical.Pandorical;
import justfatlard.pandorical.api.DreamApi;
import justfatlard.pandorical.api.Home;
import justfatlard.pandorical.api.KeybindApi;
import justfatlard.pandorical.api.Pack;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.RealmApi;
import justfatlard.pandorical.api.SettingsApi;
import justfatlard.pandorical.api.VisitApi;
import justfatlard.pandorical.settings.ServerSettings;
import justfatlard.pandorical.settings.SettingsRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.EntitySleepEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.random.RandomGenerator;

/**
 * Falling asleep, sometimes, into one of the dreams mods register, and waking from it.
 *
 * <p>Each night a player lies down in the overworld, free of any visit and of any gate, they are
 * rolled for once: a dream at the server's chance, and more for every night slept without one.
 * Three seconds into sleep, the screen mostly faded, one dream is picked by weight among those
 * switched on with somewhere to land, the pack put aside, and in they go.
 *
 * <p>Waking: the wake key, {@code /wake}, a blow that would kill, a fall below the dream's floor, a
 * teleport out by anyone, or {@link VisitApi#leave}. Their own things come back, as healthy and as
 * hungry as they lay down, with only the dream's keepsakes; laid back in bed if it is still dark.
 * While they dream they count as asleep in the world they lay down in, until its night is over.
 */
public final class Dreams implements DreamApi {
	public static final Dreams INSTANCE = new Dreams();

	private Dreams() {}

	public static final Identifier KEEPER = Identifier.fromNamespaceAndPath(Pandorical.MOD_ID, "dream");
	public static final String WAKE_KEY = Pandorical.MOD_ID + ":wake";
	/** Ticks asleep before the dream takes them: the screen has mostly faded by then. */
	public static final int FALLING_ASLEEP = 60;
	/** Game ticks a roll lasts: longer than any night, shorter than a day, so each night gives one. */
	public static final long ROLL_LASTS = 12000;
	public static final int DEFAULT_CHANCE = 10;
	public static final int DEFAULT_GROWTH = 5;

	/** A dreamer's night, kept beside their inventory so one save holds both: which dream, where they lay, their pack. */
	public record Visit(Identifier dream, Home home, BlockPos bed, Pack pack) {
		static final Codec<Visit> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Identifier.CODEC.fieldOf("dream").forGetter(Visit::dream),
			Home.CODEC.fieldOf("home").forGetter(Visit::home),
			BlockPos.CODEC.fieldOf("bed").forGetter(Visit::bed),
			Pack.CODEC.fieldOf("pack").forGetter(Visit::pack)
		).apply(instance, Visit::new));
	}

	public static final AttachmentType<Visit> VISIT = AttachmentRegistry.<Visit>builder()
		.persistent(Visit.CODEC)
		.copyOnDeath()
		.buildAndRegister(Identifier.fromNamespaceAndPath(Pandorical.MOD_ID, "dream"));

	/** Nights slept since the last dream, which weighs the next roll. */
	public static final AttachmentType<Integer> DRY_SPELL = AttachmentRegistry.<Integer>builder()
		.persistent(Codec.INT)
		.copyOnDeath()
		.buildAndRegister(Identifier.fromNamespaceAndPath(Pandorical.MOD_ID, "dream_dry_spell"));

	/** The game time this player was last rolled for, so a night gives one roll however often they lie down. */
	public static final AttachmentType<Long> LAST_ROLLED = AttachmentRegistry.<Long>builder()
		.persistent(Codec.LONG)
		.copyOnDeath()
		.buildAndRegister(Identifier.fromNamespaceAndPath(Pandorical.MOD_ID, "dream_last_rolled"));

	private final List<Dream> dreams = new CopyOnWriteArrayList<>();
	private final Map<Identifier, SettingsApi.Setting<Boolean>> toggles = new ConcurrentHashMap<>();
	private final Map<Identifier, SettingsApi.Setting<Integer>> weights = new ConcurrentHashMap<>();
	private final Set<Object> failed = ConcurrentHashMap.newKeySet();
	private SettingsApi.Setting<Boolean> enabled;
	private SettingsApi.Setting<Integer> chance;
	private SettingsApi.Setting<Integer> growth;
	/** The Dreams section of Pandorical's page, for each dream's settings to go under however late it registers. */
	private SettingsRegistry.SectionMark section;
	private boolean keyed;

	/** Players lying down who will dream once they are asleep enough. */
	private final Set<UUID> willDream = new HashSet<>();
	/** Players being laid back in bed on waking, whose lying down is no new night. */
	private final Set<UUID> laidBack = new HashSet<>();
	/** Dreamers whose night is over where they lay down: they dream on, but are asleep there no longer. */
	private final Set<UUID> nightOver = new HashSet<>();
	/** Players being taken out by {@link #wake}, whose crossing is not a way out of its own. */
	private final Set<UUID> waking = new HashSet<>();

	// --- Registration ---

	public static void register() {
		INSTANCE.listen();
	}

	private void listen() {
		EntitySleepEvents.START_SLEEPING.register((entity, bed) -> {
			if (entity instanceof ServerPlayer player) lieDown(player);
		});
		ServerPlayerEvents.ALLOW_DEATH.register((player, source, amount) -> !wokeFromDying(player));
		// Out of the dream by any way at all, another mod's teleport included: woken there and then,
		// with nothing moved, so nothing runs through the teleport again.
		ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((player, from, to) -> {
			if (waking.contains(player.getUUID())) return;
			Visit visit = player.getAttached(VISIT);
			if (visit == null) return;
			Dream dream = byId(visit.dream());
			if (dream != null && dream.roaming() == null && from.dimension().equals(dream.dimension()) && !to.dimension().equals(dream.dimension())) {
				finish(player, visit, Waking.LEFT, true);
			}
		});
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			ServerPlayer player = handler.getPlayer();
			Visit visit = player.getAttached(VISIT);
			if (visit != null && inDreamWorld(player, visit)) remind(player, byId(visit.dream()), true);
		});
		// A dreamer's ambience hears the dream: every sound far off and ringing, as dreams sound.
		ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((player, from, to) -> tellAmbience(player));
		PandoricalApi.onPlayerReady(this::tellAmbience);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			willDream.remove(handler.getPlayer().getUUID());
			laidBack.remove(handler.getPlayer().getUUID());
		});
		// Before the player is saved: a dreamer in the waking world goes to disk as themselves.
		ServerPlayerEvents.LEAVE.register(player -> {
			Dream dream = dreamOf(player);
			if (dream != null && dream.roaming() != null) wake(player, Waking.LEFT);
		});
		ServerTickEvents.END_SERVER_TICK.register(this::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			willDream.clear();
			laidBack.clear();
			nightOver.clear();
			waking.clear();
		});
		CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) -> {
			// Only with a dream to wake from: until then another mod may still keep its own /wake.
			if (dreams.isEmpty()) return;
			// Players only: anyone else is turned away by getPlayerOrException, with the game's own message.
			dispatcher.register(Commands.literal("wake").executes(command -> {
				ServerPlayer player = command.getSource().getPlayerOrException();
				return wake(player, Waking.PLAYER) ? 1 : 0;
			}));
		});
		PandoricalApi.visits().register(new VisitApi.Keeper() {
			@Override public Identifier id() { return KEEPER; }
			@Override public boolean holds(ServerPlayer player) { return player.hasAttached(VISIT); }
			@Override public boolean leave(ServerPlayer player, VisitApi.Reason why) {
				wake(player, switch (why) {
					case PLAYER -> Waking.PLAYER;
					case WORLD_ENDED -> Waking.WORLD_ENDED;
					case OUTRANKED -> Waking.OUTRANKED;
					case OPERATOR -> Waking.OPERATOR;
				});
				return !player.hasAttached(VISIT);
			}
		});
		PandoricalApi.loans().register(player -> player.hasAttached(VISIT)
			? Component.translatableWithFallback("pandorical.dream.on_loan", "dreaming") : null);
	}

	/** Pandorical's server settings: a Dreams section, and each dream's toggle and weight under it. */
	public void declare(SettingsApi.Group settings) {
		settings.section("Dreams", "A player who sleeps may wake in a dream another mod adds, their things put aside until they wake", false);
		enabled = settings.toggle("dreams", "Dreams", false)
			.describe("Sleepers sometimes dream, and wake with only what the dream lets them keep")
			.shownWhen(player -> !dreams.isEmpty());
		chance = settings.number("dreamChance", "Chance of a dream", 0, 100, 1, DEFAULT_CHANCE)
			.describe("Per cent, each night a player sleeps")
			.shownWhen(player -> !dreams.isEmpty())
			.shownWhen(enabled, true);
		growth = settings.number("dreamChanceGrowth", "More each dreamless night", 0, 50, 1, DEFAULT_GROWTH)
			.describe("Per cent added to that player's chance for every night slept without a dream, until they dream")
			.shownWhen(player -> !dreams.isEmpty())
			.shownWhen(enabled, true);
		section = ((SettingsRegistry.GroupImpl) settings).openSection();
		synchronized (this) {
			for (Dream dream : dreams) declare(dream);
		}
	}

	private void declare(Dream dream) {
		if (section == null || toggles.containsKey(dream.id())) return;
		SettingsRegistry.GroupImpl group = (SettingsRegistry.GroupImpl) PandoricalApi.settings().serverGroup(Pandorical.MOD_ID, "Pandorical");
		group.resume(section);
		String name = dream.name().getString();
		String key = dream.id().getNamespace() + "." + dream.id().getPath().replace('/', '.');
		SettingsApi.Setting<Boolean> on = group.toggle("dream." + key, name, dream.enabledByDefault())
			.describe("Dreamed at all")
			.shownWhen(enabled, true);
		SettingsApi.Setting<Integer> weight = group.number("dreamWeight." + key, name + ": how often", 0, 100, 1, dream.defaultWeight())
			.describe("Against the other dreams switched on: one weighed 50 is dreamed twice as often as one weighed 25")
			.shownWhen(enabled, true)
			.shownWhen(on, true);
		toggles.put(dream.id(), on);
		weights.put(dream.id(), weight);
	}

	@Override
	public synchronized void register(Dream dream) {
		for (Dream known : dreams) {
			if (known.id().equals(dream.id())) throw new IllegalArgumentException("A dream " + dream.id() + " is registered already");
		}
		dreams.add(dream);
		RealmApi realms = PandoricalApi.realms();
		if (dream.roaming() == null && realms.of(dream.dimension()) == null) {
			realms.register(RealmApi.Realm.covering(dream.id(), dream.name(), Set.of(dream.dimension()), RealmApi.Trait.HOLDS_PACK));
		}
		if (!keyed) {
			keyed = true;
			PandoricalApi.keybinds().register(WAKE_KEY, KeybindApi.letter('U'), "Wake from a dream", player -> wake(player, Waking.PLAYER));
			PandoricalApi.keybinds().bindByDefault(WAKE_KEY);
			// U is a keyboard's, and a dreamer on a pad would otherwise have to type /wake.
			PandoricalApi.actionMenus().promoteKeybind(WAKE_KEY, "minecraft:red_bed");
			PandoricalApi.commandHelp().describe("/wake", "Wake from a dream, back to your bed with your things.");
		}
		declare(dream);
	}

	@Override
	public List<Dream> all() {
		return List.copyOf(dreams);
	}

	@Override
	public @Nullable Dream byId(Identifier id) {
		for (Dream dream : dreams) if (dream.id().equals(id)) return dream;
		return null;
	}

	// --- Settings ---

	public boolean on(MinecraftServer server) {
		return enabled != null && enabled.get(server);
	}

	public int chance(MinecraftServer server) {
		return chance == null ? DEFAULT_CHANCE : chance.get(server);
	}

	public int growth(MinecraftServer server) {
		return growth == null ? DEFAULT_GROWTH : growth.get(server);
	}

	public boolean switchedOn(MinecraftServer server, Dream dream) {
		SettingsApi.Setting<Boolean> on = toggles.get(dream.id());
		return on == null ? dream.enabledByDefault() : on.get(server);
	}

	public int weight(MinecraftServer server, Dream dream) {
		SettingsApi.Setting<Integer> weight = weights.get(dream.id());
		return weight == null ? dream.defaultWeight() : weight.get(server);
	}

	@Override
	public void carryOver(MinecraftServer server, @Nullable Boolean on, @Nullable Integer chance, @Nullable Integer growth) {
		ServerSettings stored = ServerSettings.get(server);
		takeIfUnset(stored, "dreams", on == null ? null : String.valueOf(on));
		takeIfUnset(stored, "dreamChance", chance == null ? null : String.valueOf(Math.clamp(chance, 0, 100)));
		takeIfUnset(stored, "dreamChanceGrowth", growth == null ? null : String.valueOf(Math.clamp(growth, 0, 50)));
	}

	private static void takeIfUnset(ServerSettings stored, String key, @Nullable String value) {
		String id = Pandorical.MOD_ID + ":" + key;
		if (value != null && stored.get(id) == null) stored.put(id, value);
	}

	// --- Who is dreaming ---

	@Override
	public boolean dreaming(ServerPlayer player) {
		return player.hasAttached(VISIT);
	}

	@Override
	public boolean dreaming(ServerPlayer player, Identifier dream) {
		Visit visit = player.getAttached(VISIT);
		return visit != null && visit.dream().equals(dream);
	}

	@Override
	public @Nullable Dream dreamOf(ServerPlayer player) {
		Visit visit = player.getAttached(VISIT);
		return visit == null ? null : byId(visit.dream());
	}

	private void tellAmbience(ServerPlayer player) {
		Visit visit = player.getAttached(VISIT);
		PandoricalApi.setAmbience(player, "pandorical:dreaming", visit != null && inDreamWorld(player, visit) ? 1.0F : 0.0F);
	}

	private boolean inDreamWorld(ServerPlayer player, Visit visit) {
		Dream dream = byId(visit.dream());
		if (dream == null) return false;
		if (dream.roaming() != null) return asked(dream, () -> dream.roaming().holds(player), false);
		return player.level().dimension().equals(dream.dimension());
	}

	/**
	 * Dreamers who lay down in this level: each counts as one of its players, asleep, for the night
	 * they lay down in. A sleeper in a bed is up at dawn; a dreamer who dreams on past it would
	 * otherwise hurry every day and night along until they woke.
	 */
	public static int dreamersFrom(ServerLevel level) {
		if (INSTANCE.dreams.isEmpty() || !level.isDarkOutside()) return 0;
		int dreamers = 0;
		for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
			Visit visit = player.getAttached(VISIT);
			if (visit != null && visit.home().dimension().equals(level.dimension()) && INSTANCE.sameNight(player, level)) dreamers++;
		}
		return dreamers;
	}

	/** Dreaming in the waking world, in the very level they lay down in: {@link #dreamersFrom} has them already. */
	private static boolean countedAsDreamer(ServerPlayer player, ServerLevel level) {
		Dream dream = INSTANCE.dreamOf(player);
		return dream != null && dream.roaming() != null && level.isDarkOutside() && INSTANCE.sameNight(player, level)
			&& player.getAttached(VISIT).home().dimension().equals(level.dimension());
	}

	/** Who is up and about in this level, or in bed: its players, but for spectators and those {@link #dreamersFrom} counts. */
	public static List<ServerPlayer> awakeOrInBed(ServerLevel level) {
		List<ServerPlayer> players = new ArrayList<>();
		for (ServerPlayer player : level.players()) {
			if (!player.isSpectator() && !countedAsDreamer(player, level)) players.add(player);
		}
		return players;
	}

	/** Whether it is still the night they lay down in: not once day has come, nor by the clock for one who was off the server as it came. */
	private boolean sameNight(ServerPlayer player, ServerLevel level) {
		if (nightOver.contains(player.getUUID())) return false;
		Long rolled = player.getAttached(LAST_ROLLED);
		return rolled == null || level.getGameTime() - rolled < ROLL_LASTS;
	}

	public static boolean anyDreaming(MinecraftServer server) {
		if (INSTANCE.dreams.isEmpty()) return false;
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.hasAttached(VISIT)) return true;
		}
		return false;
	}

	/**
	 * The vanilla night skip's question, asked again with this level's dreamers counted among its
	 * players and asleep: {@code deep} for slept long enough, otherwise lying down at all.
	 */
	public static boolean enoughAsleep(ServerLevel level, boolean vanilla, boolean deep) {
		int dreamers = dreamersFrom(level);
		if (dreamers == 0) return vanilla;
		int active = dreamers;
		int asleep = dreamers;
		for (ServerPlayer player : awakeOrInBed(level)) {
			active++;
			if (deep ? player.isSleepingLongEnough() : player.isSleeping()) asleep++;
		}
		int percentage = level.getGameRules().get(GameRules.PLAYERS_SLEEPING_PERCENTAGE);
		return asleep >= Math.max(1, Mth.ceil(active * percentage / 100.0F));
	}

	// --- The roll ---

	/** This player's odds tonight, per cent: the chance, and the growth for each dreamless night. */
	public int odds(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		int dry = player.getAttachedOrElse(DRY_SPELL, 0);
		return Math.min(100, chance(server) + dry * growth(server));
	}

	/** Whether this player is to dream once asleep enough. */
	public boolean willDream(ServerPlayer player) {
		return willDream.contains(player.getUUID());
	}

	private void lieDown(ServerPlayer player) {
		if (laidBack.remove(player.getUUID())) return;
		MinecraftServer server = player.level().getServer();
		if (!on(server) || !anyDreamable(server)) return;
		if (!free(player)) return;
		if (!player.level().dimension().equals(Level.OVERWORLD) || player.isSpectator()) return;
		long now = player.level().getGameTime();
		Long last = player.getAttached(LAST_ROLLED);
		// A time behind the last roll is another world's clock (a copied save, a reset): rolled long ago.
		if (last != null && last <= now && now - last < ROLL_LASTS) return;
		player.setAttached(LAST_ROLLED, now);
		int dry = player.getAttachedOrElse(DRY_SPELL, 0);
		if (ThreadLocalRandom.current().nextInt(100) < odds(player)) {
			player.removeAttached(DRY_SPELL);
			willDream.add(player.getUUID());
		} else {
			player.setAttached(DRY_SPELL, dry + 1);
		}
	}

	/** Not dreaming, on no visit, at no gate. */
	private boolean free(ServerPlayer player) {
		return !player.hasAttached(VISIT) && PandoricalApi.visits().heldBy(player) == null && !PandoricalApi.isHeld(player);
	}

	/** Whether a roll could lead anywhere: a night with no dream switched on is not a dreamless one. */
	private boolean anyDreamable(MinecraftServer server) {
		for (Dream dream : dreams) {
			if (switchedOn(server, dream) && weight(server, dream) > 0) return true;
		}
		return false;
	}

	// --- The pick ---

	/** A dream picked, with its level and where in it they land: neither for one in the waking world, which finds its own. */
	public record Choice(Dream dream, @Nullable ServerLevel level, @Nullable Vec3 at) {}

	/**
	 * One dream by weight among those switched on with somewhere to land. Each is asked for its
	 * landing only once picked, and one with nowhere is put out of the draw and the rest drawn
	 * again: the same odds as drawing among those with a landing, for fewer landings looked for.
	 */
	public @Nullable Choice pick(ServerPlayer player, RandomGenerator random) {
		MinecraftServer server = player.level().getServer();
		List<Dream> pool = new ArrayList<>();
		List<Integer> weighed = new ArrayList<>();
		for (Dream dream : dreams) {
			int weight = switchedOn(server, dream) ? weight(server, dream) : 0;
			if (weight <= 0 || dream.roaming() == null && server.getLevel(dream.dimension()) == null) continue;
			pool.add(dream);
			weighed.add(weight);
		}
		while (!pool.isEmpty()) {
			int total = 0;
			for (int weight : weighed) total += weight;
			int draw = random.nextInt(total);
			int i = 0;
			while (draw >= weighed.get(i)) draw -= weighed.get(i++);
			Choice choice = landing(player, pool.get(i));
			if (choice != null) return choice;
			pool.remove(i);
			weighed.remove(i);
		}
		return null;
	}

	private @Nullable Choice landing(ServerPlayer player, Dream dream) {
		if (dream.roaming() != null) return asked(dream, () -> dream.roaming().ready(player), false) ? new Choice(dream, null, null) : null;
		ServerLevel level = player.level().getServer().getLevel(dream.dimension());
		if (level == null) return null;
		Vec3 at = asked(dream, () -> dream.arrival().apply(player, level), null);
		return at == null ? null : new Choice(dream, level, at);
	}

	// --- Falling asleep ---

	@Override
	public boolean dreamNow(ServerPlayer player, @Nullable Identifier which) {
		if (!free(player) || player.isDeadOrDying() || player.isSpectator()) return false;
		Choice choice;
		if (which == null) {
			choice = pick(player, ThreadLocalRandom.current());
		} else {
			Dream dream = byId(which);
			choice = dream == null ? null : landing(player, dream);
		}
		return choice != null && enter(player, choice);
	}

	/** Their pack, mode and vitals are left alone: what is changed for the dream is the mod's to change and put back. */
	private boolean roam(ServerPlayer player, Dream dream) {
		BlockPos bed = player.getSleepingPos().orElse(player.blockPosition());
		if (player.isSleeping()) player.stopSleeping();
		player.setAttached(VISIT, new Visit(dream.id(), Home.of(player), bed, Pack.take(player)));
		if (!asked(dream, () -> dream.roaming().enter(player, bed), false)) {
			player.removeAttached(VISIT);
			return false;
		}
		tellAmbience(player);
		remind(player, dream, false);
		return true;
	}

	private boolean enter(ServerPlayer player, Choice choice) {
		if (choice.dream().roaming() != null) return roam(player, choice.dream());
		Dream dream = choice.dream();
		Rules rules = dream.rules();
		BlockPos bed = player.getSleepingPos().orElse(player.blockPosition());
		if (player.isSleeping()) player.stopSleeping();
		Home home = Home.of(player);

		EnumSet<Pack.Part> parts = EnumSet.of(Pack.Part.INVENTORY, Pack.Part.HANDS, Pack.Part.ADDED_SLOTS,
			Pack.Part.VITALS, Pack.Part.GAME_MODE, Pack.Part.FLIGHT);
		if (!rules.keepEffects()) parts.add(Pack.Part.EFFECTS);
		Pack pack = Pack.take(player, parts);
		// As they lay down: the dream is no free heal, and waking puts back these same.
		pack.vitals().restore(player);
		player.setAttached(VISIT, new Visit(dream.id(), home, bed, pack));
		GameType mode = rules.gameMode();
		if (mode != null && player.gameMode() != mode) player.setGameMode(mode);
		// Flight granted in the waking world (a mod, a command) stays there.
		if (!player.isCreative() && !player.isSpectator()) {
			player.getAbilities().mayfly = rules.flight();
			if (!rules.flight()) player.getAbilities().flying = false;
			player.onUpdateAbilities();
		}

		Vec3 at = choice.at();
		float yaw = ThreadLocalRandom.current().nextFloat() * 360F;
		PandoricalApi.visits().throughDoor(() -> player.teleportTo(choice.level(), at.x, at.y, at.z, Set.<Relative>of(), yaw, 0F, true));
		if (!player.level().dimension().equals(choice.level().dimension())) {
			// Something refused the way in: nothing lost, nothing changed.
			player.removeAttached(VISIT);
			pack.restore(player, true);
			return false;
		}
		if (rules.nightVision()) seeInTheDark(player);
		choice.level().playSound(null, BlockPos.containing(at), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1.0F, 0.7F);
		remind(player, dream, false);
		return true;
	}

	/** In chat, which outlasts the loading screen and is there to scroll back to. */
	private void remind(ServerPlayer player, @Nullable Dream dream, boolean rejoined) {
		Component said = Component.translatableWithFallback("pandorical.dream.arrive",
			"You are dreaming. Press your wake key (U unless you changed it) or type /wake to wake.");
		Component line = dream == null ? said : asked(dream, () -> dream.hooks().arrived(player, rejoined, said), said);
		if (line != null) player.sendSystemMessage(line);
	}

	private static void seeInTheDark(ServerPlayer player) {
		player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, MobEffectInstance.INFINITE_DURATION, 0, true, false));
	}

	// --- Each tick ---

	private void tick(MinecraftServer server) {
		if (!willDream.isEmpty()) {
			for (Iterator<UUID> it = willDream.iterator(); it.hasNext(); ) {
				ServerPlayer player = server.getPlayerList().getPlayer(it.next());
				if (player == null || !player.isSleeping()) {
					it.remove();
				} else if (player.getSleepTimer() >= FALLING_ASLEEP) {
					it.remove();
					dreamNow(player, null);
				}
			}
		}
		if (dreams.isEmpty()) return;
		boolean second = server.getTickCount() % 20 == 0;
		for (ServerPlayer player : List.copyOf(server.getPlayerList().getPlayers())) {
			Visit visit = player.getAttached(VISIT);
			if (visit == null) continue;
			ServerLevel laidDown = server.getLevel(visit.home().dimension());
			if (laidDown != null && !laidDown.isDarkOutside()) nightOver.add(player.getUUID());
			Dream dream = byId(visit.dream());
			if (!inDreamWorld(player, visit)) {
				// A visit outliving its dream (a death another mod kept from waking them, a dream gone
				// from the server): the pack comes back, and nothing carried since is lost.
				if (second && !player.isDeadOrDying()) finish(player, visit, Waking.LEFT, false);
				continue;
			}
			if (dream.roaming() == null && player.getY() < player.level().getMinY() - dream.rules().wakeBelow()) {
				wake(player, Waking.FELL);
				continue;
			}
			if (second && dream.rules().nightVision() && !player.hasEffect(MobEffects.NIGHT_VISION)) seeInTheDark(player);
			asked(dream, () -> {
				dream.hooks().tick(player);
				return null;
			}, null);
		}
	}

	/** A blow that would kill a dreamer wakes them instead, alive; false lets the death go ahead. */
	private boolean wokeFromDying(ServerPlayer player) {
		Visit visit = player.getAttached(VISIT);
		if (visit == null || !inDreamWorld(player, visit)) return false;
		Dream dream = byId(visit.dream());
		if (dream == null || dream.roaming() != null || !dream.rules().wakeOnDeath()) return false;
		// Alive for the moment it takes to wake, where health is put back as it was.
		player.setHealth(1F);
		player.clearFire();
		player.resetFallDistance();
		return wake(player, Waking.DIED);
	}

	// --- Waking ---

	@Override
	public boolean wake(ServerPlayer player, Waking why) {
		Visit visit = player.getAttached(VISIT);
		if (visit == null) return false;
		if (!inDreamWorld(player, visit)) {
			finish(player, visit, Waking.LEFT, false);
			return true;
		}
		Dream dream = byId(visit.dream());
		if (dream.roaming() != null) {
			if (!asked(dream, () -> dream.roaming().leave(player, why), false)) return false;
			finish(player, visit, why, false);
			if (why == Waking.PLAYER || why == Waking.DIED) backToBed(player, player.level(), visit.bed());
			return true;
		}
		ServerLevel to;
		waking.add(player.getUUID());
		try {
			to = visit.home().lead(player);
		} finally {
			waking.remove(player.getUUID());
		}
		if (to == null) {
			Pandorical.LOGGER.warn("[pandorical] {} could not be taken out of their dream; they dream on", player.getName().getString());
			return false;
		}
		finish(player, visit, why, true);
		if (why == Waking.PLAYER || why == Waking.DIED || why == Waking.FELL) backToBed(player, to, visit.bed());
		return true;
	}

	/** {@link #wake} for a player who may not be in a dream at all, for the test kit: true if they were. */
	public boolean wakeIfDreaming(ServerPlayer player) {
		return player.hasAttached(VISIT) && wake(player, Waking.OPERATOR);
	}

	/**
	 * Everything about dreaming undone, wherever the player now is. With {@code fromTheDream}, what
	 * they carry is the dream's and cleared, but for its keepsakes; without, it is the waking world's and kept.
	 */
	private void finish(ServerPlayer player, Visit visit, Waking why, boolean fromTheDream) {
		Dream dream = byId(visit.dream());
		List<ItemStack> kept = new ArrayList<>();
		if (fromTheDream) {
			Predicate<ItemStack> keepsake = dream == null ? stack -> false : dream.keepsake();
			visit.pack().restore(player, true, stack -> {
				if (!asked(dream, () -> keepsake.test(stack), false)) return false;
				kept.add(stack.copy());
				return true;
			});
		} else {
			visit.pack().restore(player, false);
		}
		MobEffectInstance sight = player.getEffect(MobEffects.NIGHT_VISION);
		if (sight != null && sight.isInfiniteDuration() && (dream == null || dream.rules().nightVision())) {
			player.removeEffect(MobEffects.NIGHT_VISION);
		}
		player.removeAttached(VISIT);
		nightOver.remove(player.getUUID());
		tellAmbience(player);
		player.containerMenu.broadcastChanges();

		Component said = switch (why) {
			case LEFT -> null;
			case DIED -> Component.translatableWithFallback("pandorical.dream.startled", "You woke with a start.");
			case FELL -> Component.translatableWithFallback("pandorical.dream.fell", "You fell, and woke with a start.");
			default -> Component.translatableWithFallback("pandorical.dream.woke", "You woke from a dream.");
		};
		Component line = dream == null ? said : asked(dream, () -> dream.hooks().woke(player, why, List.copyOf(kept), said), said);
		if (line != null) player.sendOverlayMessage(line);
	}

	/** Lain back down if it is still dark and the bed is still there and free, so the night can end as nights do. */
	private void backToBed(ServerPlayer player, ServerLevel level, BlockPos bed) {
		if (!level.isDarkOutside() || !level.hasChunkAt(bed) || !level.getBlockState(bed).is(BlockTags.BEDS)) return;
		if (level.getBlockState(bed).getValue(BedBlock.OCCUPIED)) return;
		laidBack.add(player.getUUID());
		try {
			if (player.startSleeping(bed)) level.updateSleepingPlayerList();
		} finally {
			laidBack.remove(player.getUUID());
		}
	}

	// --- Moving over ---

	@Override
	public void adopt(ServerPlayer player, Dreamer dreamer) {
		if (player.hasAttached(VISIT)) return;
		player.setAttached(VISIT, new Visit(dreamer.dream(), dreamer.home(), dreamer.bed(), dreamer.pack()));
	}

	@Override
	public void adoptNights(ServerPlayer player, int dryNights, @Nullable Long lastRolled) {
		if (dryNights > 0 && !player.hasAttached(DRY_SPELL)) player.setAttached(DRY_SPELL, dryNights);
		if (lastRolled != null && !player.hasAttached(LAST_ROLLED)) player.setAttached(LAST_ROLLED, lastRolled);
	}

	/** One that throws is logged once and counted as {@code otherwise}. */
	private <T> T asked(@Nullable Dream dream, Supplier<T> question, T otherwise) {
		try {
			return question.get();
		} catch (RuntimeException e) {
			Object who = dream == null ? this : dream.id();
			if (failed.add(who)) Pandorical.LOGGER.error("[pandorical] dream {} failed; it is skipped wherever it fails", who, e);
			return otherwise;
		}
	}
}
