package justfatlard.pandorical.client.render;

import justfatlard.pandorical.client.settings.ClientPrefs;
import justfatlard.pandorical.client.settings.ClientSettings;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMaps;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import it.unimi.dsi.fastutil.objects.Reference2IntMap;
import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import it.unimi.dsi.fastutil.objects.ReferenceSet;
import justfatlard.pandorical.client.api.ClientSettingsApi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.allay.Allay;
import net.minecraft.world.entity.animal.squid.GlowSquid;
import net.minecraft.world.entity.decoration.GlowItemFrame;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enderman;
import net.minecraft.world.entity.monster.cubemob.MagmaCube;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.entity.projectile.arrow.SpectralArrow;
import net.minecraft.world.entity.projectile.hurtingprojectile.DragonFireball;
import net.minecraft.world.entity.projectile.hurtingprojectile.LargeFireball;
import net.minecraft.world.entity.projectile.hurtingprojectile.SmallFireball;
import net.minecraft.world.entity.projectile.hurtingprojectile.WitherSkull;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BlockItemStateProperties;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;

/**
 * A torch in hand, a glowing item on the ground or a burning mob lights the blocks around it as it
 * moves. Light is added where vanilla and Sodium both ask for it ({@code LightCoordsUtil.getLightCoords}
 * for blocks, {@code EntityRenderer.getBlockLightLevel} for entities), and the chunk sections a light
 * moves through are rebuilt through {@code ClientLevel.setSectionRangeDirty}, which Sodium also hears.
 *
 * <p>Chunk sections are built on worker threads, so the sources they read are one immutable snapshot,
 * replaced whole whenever a light moves, comes or goes, and left alone when nothing changed. The
 * entities are walked every tick by default, not every few: a torch in the player's own hand
 * trailing its light by a tick or more is plain to see, and the walk is cheap once it allocates
 * nothing. A slow computer can choose a walk every 2, 5 or 10 ticks instead.
 *
 * <p>What gives light, and how much, follows LambDynamicLights' built-in values where it has one:
 * held and worn items (the item table below, else the block's light, with an item's stored block
 * state applied), mobs that glow by nature, frames and displays showing a lit item or block, a
 * swelling creeper or lit TNT, and flames put out by water. Burning is always 15.
 */
public final class DynamicLights {
	private DynamicLights() {}

	/** How far from the camera an entity can be and still light anything. */
	private static final double REACH = 64.0;

	/** What a mob with the glowing effect gives: under a torch's 14, so it never outshines one. */
	public static final int GLOWING_LEVEL = 8;
	/** A swelling creeper's light in the simple mode, and the most the fancy one reaches. */
	public static final int CREEPER_LEVEL = 10;
	/** Primed TNT's light in the simple mode, and the most the fancy one reaches as the fuse runs out. */
	public static final int TNT_LEVEL = 10;

	private static final Pref<Boolean> ON = Pref.bool("dynamic_lights", true);
	private static final Pref<String> RATE = Pref.string("dynamic_lights_rate", "1");
	private static final Pref<Boolean> WATER = Pref.bool("dynamic_lights_water", true);
	private static final Pref<Boolean> ENTITIES = Pref.bool("dynamic_lights_entities", true);
	private static final Pref<Boolean> SELF = Pref.bool("dynamic_lights_self", true);
	private static final Pref<Boolean> GLOWING = Pref.bool("dynamic_lights_glowing", true);
	private static final Pref<String> CREEPER = Pref.string("dynamic_lights_creeper", "simple");
	private static final Pref<String> TNT = Pref.string("dynamic_lights_tnt", "off");

	/** Hands first, then what is worn, a horse's armour included; the brightest of them wins. */
	private static final EquipmentSlot[] CARRIED = {
		EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND, EquipmentSlot.HEAD, EquipmentSlot.CHEST,
		EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.BODY
	};

	/** Items whose light is not their block's, or that have no block; filled on first use. */
	private static Reference2IntMap<Item> itemLevels;
	/** Open flames, out when their holder's head (or, on the ground, the item) is in water. */
	private static ReferenceSet<Item> doused;

	/** Ticks since the lights were last walked, for the slower update rates. */
	private static int sinceWalk = Integer.MAX_VALUE - 1;

	/** Light positions and levels, read by chunk builders without a lock. */
	private record Snapshot(double[] x, double[] y, double[] z, int[] level, int count) {
		static final Snapshot EMPTY = new Snapshot(new double[0], new double[0], new double[0], new int[0], 0);
	}

	private static volatile Snapshot snapshot = Snapshot.EMPTY;

	/** Where each lit entity was last drawn from, so a move rebuilds the sections it left and entered. */
	private record Lit(int blockX, int blockY, int blockZ, int level) {}

	/** Lit entities by id as of the last tick, and the map this tick fills; swapped each tick rather than rebuilt. */
	private static Int2ObjectMap<Lit> lastLit = new Int2ObjectOpenHashMap<>();
	private static Int2ObjectMap<Lit> seen = new Int2ObjectOpenHashMap<>();

	/** This tick's lights, gathered on the client thread only and never handed to a chunk builder. */
	private static double[] xs = new double[16], ys = new double[16], zs = new double[16];
	private static int[] levels = new int[16];

	public static void register() {
		ClientSettingsApi.Group group = ClientSettings.INSTANCE.group("pandorical", "Pandorical")
			.toggle(ON.key, "Dynamic lights",
				lambDynamicLightsInstalled()
					? "Left to LambDynamicLights, which is installed"
					: "A torch in hand, a glowing item on the ground or a burning mob lights what is around it",
				ON::get, ON::set)
			.defaultsTo(true);

		Map<String, String> rates = new LinkedHashMap<>();
		rates.put("1", "Every tick");
		rates.put("2", "Every 2 ticks");
		rates.put("5", "Every 5 ticks");
		rates.put("10", "Every 10 ticks");
		Map<String, String> creeper = new LinkedHashMap<>();
		creeper.put("off", "Off");
		creeper.put("simple", "Simple");
		creeper.put("fancy", "Fancy");
		group.section("Dynamic lights", "Which things give light, and how often it follows them", true)
			.choice(RATE.key, "How often lights move", "Less often is lighter on a slow computer, but a light trails what carries it",
				rates, RATE::get, RATE::set)
			.defaultsTo("1").enabledWhen(ON::get)
			.toggle(WATER.key, "Water puts out flames", "Torches, campfires, lava buckets and fire charges give no light underwater",
				WATER::get, WATER::set)
			.defaultsTo(true).enabledWhen(ON::get)
			.toggle(ENTITIES.key, "Light from mobs and other entities", "Off lights only players, and what they hold and wear",
				ENTITIES::get, ENTITIES::set)
			.defaultsTo(true).enabledWhen(ON::get)
			.toggle(SELF.key, "Your own light", "What you hold lights your surroundings in first person",
				SELF::get, SELF::set)
			.defaultsTo(true).enabledWhen(ON::get)
			.toggle(GLOWING.key, "Glowing mobs", "A mob with the glowing effect gives a dim light",
				GLOWING::get, GLOWING::set)
			.defaultsTo(true).enabledWhen(ON::get)
			.choice(CREEPER.key, "Creepers about to explode", "Simple is one steady light; fancy brightens as it swells",
				creeper, CREEPER::get, CREEPER::set)
			.defaultsTo("simple").enabledWhen(ON::get)
			.choice(TNT.key, "Lit TNT", "Simple is one steady light; fancy brightens as the fuse burns down",
				new LinkedHashMap<>(creeper), TNT::get, TNT::set)
			.defaultsTo("off").enabledWhen(ON::get);

		ClientTickEvents.END_CLIENT_TICK.register(DynamicLights::tick);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> clear());
	}

	public static boolean active() {
		return ON.get() && !lambDynamicLightsInstalled();
	}

	/** The block light the nearest dynamic light gives this position, 0 when none reaches it. */
	public static int levelAt(BlockPos pos) {
		Snapshot lights = snapshot;
		if (lights.count == 0) return 0;

		double cx = pos.getX() + 0.5, cy = pos.getY() + 0.5, cz = pos.getZ() + 0.5;
		int best = 0;
		for (int i = 0; i < lights.count; i++) {
			int level = lights.level[i];
			if (level <= best) continue;
			double dx = lights.x[i] - cx, dy = lights.y[i] - cy, dz = lights.z[i] - cz;
			double distanceSq = dx * dx + dy * dy + dz * dz;
			if (distanceSq >= level * level) continue;
			int here = (int) (level - Math.sqrt(distanceSq));
			if (here > best) best = here;
		}
		return Math.min(best, 15);
	}

	/**
	 * How brightly an entity lights its surroundings under the player's settings, 0 for not at all.
	 * Burning is always 15; otherwise the brightest of what it is, what it holds or wears, what it
	 * carries or shows, and whether it glows.
	 */
	public static int levelOf(Entity entity) {
		if (entity.isOnFire()) return 15;
		boolean water = WATER.get();
		int level = GLOWING.get() && entity.isCurrentlyGlowing() ? GLOWING_LEVEL : 0;

		if (entity instanceof LivingEntity living) {
			boolean underwater = water && living.isUnderWater();
			for (EquipmentSlot slot : CARRIED) {
				level = Math.max(level, levelOf(living.getItemBySlot(slot), underwater));
				if (level >= 15) return 15;
			}
		}
		return Math.max(level, ownLevel(entity, water));
	}

	/** The light an entity gives by what it is, apart from burning, glowing and its equipment. */
	private static int ownLevel(Entity entity, boolean water) {
		return switch (entity) {
			case ItemEntity item -> levelOf(item.getItem(), water && item.isInWater());
			case Blaze blaze -> blaze.isInWaterOrRain() ? 4 : 10;
			case GlowSquid squid -> (int) Mth.clampedLerp(1.0F - squid.getDarkTicksRemaining() / 10.0F, 0.0F, 12.0F);
			case MagmaCube cube -> cube.squish > 0.6F ? 11 : 8;
			case Allay ignored -> 8;
			case Creeper creeper -> creeperLevel(creeper.getSwelling(0.0F), CREEPER.get());
			case PrimedTnt tnt -> tntLevel(tnt.getFuse(), TNT.get());
			case GlowItemFrame frame -> Math.max(12, levelOf(frame.getItem(), false));
			case ItemFrame frame -> levelOf(frame.getItem(), false);
			case SpectralArrow ignored -> 8;
			case LargeFireball fireball -> water && fireball.isInWater() ? 0 : 14;
			case SmallFireball fireball -> water && fireball.isInWater() ? 0 : 12;
			case DragonFireball ignored -> 14;
			case WitherSkull ignored -> 12;
			case FallingBlockEntity falling -> falling.getBlockState().getLightEmission();
			case AbstractMinecart minecart -> minecart.getDisplayBlockState().getLightEmission();
			case Display.BlockDisplay display -> display.getBlockState().getLightEmission();
			case Display.ItemDisplay display -> levelOf(display.getItemStack(), false);
			case Enderman enderman -> {
				BlockState carried = enderman.getCarriedBlock();
				yield carried == null ? 0 : carried.getLightEmission();
			}
			case ItemSupplier thrown -> levelOf(thrown.getItem(), water && entity.isInWater());
			default -> 0;
		};
	}

	/** A creeper's light for how far it has swollen (0 calm, about 1 at the blast) in a mode: off, simple or fancy. */
	public static int creeperLevel(float swelling, String mode) {
		if (swelling <= 0.001F) return 0;
		return switch (mode) {
			case "simple" -> CREEPER_LEVEL;
			case "fancy" -> Math.clamp((int) (swelling * CREEPER_LEVEL), 0, 15);
			default -> 0;
		};
	}

	/** Primed TNT's light for the ticks left on its fuse in a mode: off, simple or fancy. */
	public static int tntLevel(int fuse, String mode) {
		return switch (mode) {
			case "simple" -> TNT_LEVEL;
			case "fancy" -> Math.clamp((int) (TNT_LEVEL * (1.0F - fuse / (float) PrimedTnt.DEFAULT_FUSE_TIME)), 0, TNT_LEVEL);
			default -> 0;
		};
	}

	/** An item's light, held or lying anywhere dry. */
	public static int levelOf(ItemStack stack) {
		return levelOf(stack, false);
	}

	/**
	 * An item's light; {@code doused} says it is in water (its holder's eyes, or the item itself on
	 * the ground) and water puts flames out, so a torch, campfire, lava bucket or fire charge gives none.
	 */
	public static int levelOf(ItemStack stack, boolean doused) {
		if (stack.isEmpty()) return 0;
		Item item = stack.getItem();
		if (doused && douses().contains(item)) return 0;
		int listed = itemLevels().getInt(item);
		if (listed > 0) return listed;
		if (item instanceof BlockItem block) {
			BlockState state = block.getBlock().defaultBlockState();
			BlockItemStateProperties stored = stack.get(DataComponents.BLOCK_STATE);
			if (stored != null && !stored.isEmpty()) state = stored.apply(state);
			return state.getLightEmission();
		}
		return 0;
	}

	/**
	 * LambDynamicLights' built-in values where it has one; magma cream, which it has none for, is
	 * given the 8 of the other dim ingredients.
	 */
	private static Reference2IntMap<Item> itemLevels() {
		if (itemLevels == null) {
			Reference2IntMap<Item> levels = new Reference2IntOpenHashMap<>();
			levels.put(Items.LAVA_BUCKET, 15);
			levels.put(Items.GLOW_BERRIES, 14);
			levels.put(Items.GLOW_INK_SAC, 12);
			levels.put(Items.BLAZE_ROD, 10);
			levels.put(Items.BLAZE_POWDER, 10);
			levels.put(Items.FIRE_CHARGE, 10);
			levels.put(Items.GLOWSTONE_DUST, 10);
			levels.put(Items.PRISMARINE_CRYSTALS, 10);
			levels.put(Items.NETHER_STAR, 8);
			levels.put(Items.SPECTRAL_ARROW, 8);
			levels.put(Items.MAGMA_CREAM, 8);
			itemLevels = levels;
		}
		return itemLevels;
	}

	private static ReferenceSet<Item> douses() {
		if (doused == null) {
			ReferenceSet<Item> flames = new ReferenceOpenHashSet<>();
			flames.add(Items.TORCH);
			flames.add(Items.SOUL_TORCH);
			flames.add(Items.REDSTONE_TORCH);
			flames.add(Items.COPPER_TORCH);
			flames.add(Items.CAMPFIRE);
			flames.add(Items.SOUL_CAMPFIRE);
			flames.add(Items.LAVA_BUCKET);
			flames.add(Items.FIRE_CHARGE);
			doused = flames;
		}
		return doused;
	}

	private static void tick(Minecraft client) {
		ClientLevel level = client.level;
		if (level == null || client.player == null || !active()) {
			if (!lastLit.isEmpty() && level != null) dirtyAll(level);
			clear();
			return;
		}
		if (++sinceWalk < rate()) return;
		sinceWalk = 0;

		boolean entities = ENTITIES.get();
		Entity hidden = !SELF.get() && client.options.getCameraType().isFirstPerson() ? client.getCameraEntity() : null;
		double reachSq = REACH * REACH;
		double px = client.player.getX(), py = client.player.getY(), pz = client.player.getZ();

		// Gathered into buffers kept from tick to tick; the snapshot the chunk builders read is
		// only replaced, as a copy, when a light actually moved, came or went.
		int count = 0;
		seen.clear();

		for (Entity entity : level.entitiesForRendering()) {
			if (entity == hidden || (!entities && !(entity instanceof Player))) continue;
			if (entity.distanceToSqr(px, py, pz) > reachSq) continue;
			int light = levelOf(entity);
			if (light <= 0) continue;

			AABB box = entity.getBoundingBox();
			double x = (box.minX + box.maxX) / 2, y = (box.minY + box.maxY) / 2, z = (box.minZ + box.maxZ) / 2;
			if (count == xs.length) {
				int grown = xs.length * 2;
				xs = Arrays.copyOf(xs, grown);
				ys = Arrays.copyOf(ys, grown);
				zs = Arrays.copyOf(zs, grown);
				levels = Arrays.copyOf(levels, grown);
			}
			xs[count] = x;
			ys[count] = y;
			zs[count] = z;
			levels[count] = light;
			count++;

			int bx = Mth.floor(x), by = Mth.floor(y), bz = Mth.floor(z);
			Lit before = lastLit.get(entity.getId());
			Lit now;
			if (before != null && before.blockX == bx && before.blockY == by && before.blockZ == bz && before.level == light) {
				now = before;
			} else {
				now = new Lit(bx, by, bz, light);
				if (before != null) dirtyAround(level, before);
				dirtyAround(level, now);
			}
			seen.put(entity.getId(), now);
		}

		for (Int2ObjectMap.Entry<Lit> gone : Int2ObjectMaps.fastIterable(lastLit)) {
			if (!seen.containsKey(gone.getIntKey())) dirtyAround(level, gone.getValue());
		}

		Int2ObjectMap<Lit> swap = lastLit;
		lastLit = seen;
		seen = swap;
		if (!sameAs(snapshot, count)) {
			snapshot = count == 0 ? Snapshot.EMPTY : new Snapshot(
				Arrays.copyOf(xs, count), Arrays.copyOf(ys, count), Arrays.copyOf(zs, count), Arrays.copyOf(levels, count), count);
		}
	}

	/** Whether the lights gathered this tick are exactly the ones already published. */
	private static boolean sameAs(Snapshot published, int count) {
		if (published.count != count) return false;
		for (int i = 0; i < count; i++) {
			if (published.level[i] != levels[i] || published.x[i] != xs[i] || published.y[i] != ys[i] || published.z[i] != zs[i]) return false;
		}
		return true;
	}

	private static void dirtyAround(ClientLevel level, Lit lit) {
		int r = lit.level;
		level.setSectionRangeDirty(
			SectionPos.blockToSectionCoord(lit.blockX - r), SectionPos.blockToSectionCoord(lit.blockY - r),
			SectionPos.blockToSectionCoord(lit.blockZ - r), SectionPos.blockToSectionCoord(lit.blockX + r),
			SectionPos.blockToSectionCoord(lit.blockY + r), SectionPos.blockToSectionCoord(lit.blockZ + r));
	}

	private static void dirtyAll(ClientLevel level) {
		for (Lit lit : lastLit.values()) dirtyAround(level, lit);
	}

	private static void clear() {
		lastLit.clear();
		seen.clear();
		snapshot = Snapshot.EMPTY;
		sinceWalk = Integer.MAX_VALUE - 1;
	}

	/** Ticks between walks of the entities: 1, 2, 5 or 10. */
	private static int rate() {
		return switch (RATE.get()) {
			case "2" -> 2;
			case "5" -> 5;
			case "10" -> 10;
			default -> 1;
		};
	}

	private static boolean lambDynamicLightsInstalled() {
		return FabricLoader.getInstance().isModLoaded("lambdynlights");
	}

	/** One setting, read from {@link ClientPrefs} once and kept, since that rereads its file on every call. */
	private static final class Pref<T> {
		final String key;
		final T fallback;
		private final Function<String, T> parse;
		private T value;

		private Pref(String key, T fallback, Function<String, T> parse) {
			this.key = key;
			this.fallback = fallback;
			this.parse = parse;
		}

		static Pref<Boolean> bool(String key, boolean fallback) {
			return new Pref<>(key, fallback, Boolean::parseBoolean);
		}

		static Pref<String> string(String key, String fallback) {
			return new Pref<>(key, fallback, text -> text);
		}

		T get() {
			if (value == null) {
				try {
					value = parse.apply(ClientPrefs.get(key, String.valueOf(fallback)));
				} catch (RuntimeException e) {
					value = fallback;
				}
			}
			return value;
		}

		void set(T next) {
			value = next;
			ClientPrefs.set(key, String.valueOf(next));
		}
	}
}
