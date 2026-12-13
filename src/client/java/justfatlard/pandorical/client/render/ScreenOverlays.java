package justfatlard.pandorical.client.render;

import justfatlard.pandorical.client.api.ClientSettingsApi;
import justfatlard.pandorical.client.settings.Pref;
import justfatlard.pandorical.settings.Colors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.environment.BlindnessFogEnvironment;
import net.minecraft.client.renderer.fog.environment.DarknessFogEnvironment;
import net.minecraft.client.renderer.fog.environment.FogEnvironment;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectUtil;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * How the game's screen overlays are drawn: fire, water and the inside of a block over the view;
 * a carved pumpkin, a spyglass, powdered snow and a nether portal over the HUD; an elder guardian's
 * curse, the cooldown over a hotbar item, the hand while the HUD is hidden or you are invisible, a
 * totem's pop and a held totem, how far you see through lava, water and powdered snow, and how hard
 * blindness and darkness close in.
 * Every setting defaults to the game's own look.
 */
public final class ScreenOverlays {
	private ScreenOverlays() {}

	private static final Pref<Integer> FIRE_LOWERED = Pref.integer("overlay_fire_lowered", 0);
	private static final Pref<Integer> FIRE_OPACITY = Pref.integer("overlay_fire_opacity", 90);
	private static final Pref<Boolean> FIRE_IMMUNE = Pref.bool("overlay_fire_hidden_when_immune", false);
	private static final Pref<Boolean> WATER = Pref.bool("overlay_water", true);
	private static final Pref<Integer> IN_BLOCK = Pref.integer("overlay_in_block_brightness", 10);
	private static final Pref<Integer> WORN = Pref.integer("overlay_worn_opacity", 100);
	private static final Pref<List<String>> WORN_BY_ITEM = Pref.strings("overlay_worn_by_item", glassTints());
	private static final Pref<Integer> SPYGLASS = Pref.integer("overlay_spyglass_opacity", 100);
	private static final Pref<Integer> SPYGLASS_BACKGROUND = Pref.color("overlay_spyglass_background", 0xFF000000);
	private static final Pref<Integer> FREEZING = Pref.integer("overlay_freezing_opacity", 100);
	private static final Pref<Integer> PORTAL = Pref.integer("overlay_portal_opacity", 100);
	private static final Pref<Integer> ELDER_OPACITY = Pref.integer("overlay_elder_guardian_opacity", 100);
	private static final Pref<Integer> ELDER_SCALE = Pref.integer("overlay_elder_guardian_scale", 100);
	private static final Pref<Integer> COOLDOWN = Pref.color("overlay_cooldown_color", 0x7FFFFFFF);
	private static final Pref<Boolean> HAND_HUD_HIDDEN = Pref.bool("overlay_hand_with_hud_hidden", false);
	private static final Pref<Integer> HAND_INVISIBLE = Pref.integer("overlay_hand_while_invisible", 0);
	private static final Pref<Integer> TOTEM = Pref.integer("overlay_totem_size", 100);
	private static final Pref<Integer> LAVA_SIGHT = Pref.integer("overlay_lava_sight", 0);
	private static final Pref<Integer> WATER_SIGHT = Pref.integer("overlay_water_sight", 100);
	private static final Pref<Integer> POWDER_SNOW_SIGHT = Pref.integer("overlay_powder_snow_sight", 0);
	private static final Pref<Boolean> SIGHT_ONLY_SAFE = Pref.bool("overlay_sight_only_when_safe", true);
	private static final Pref<Integer> HELD_TOTEM = Pref.integer("overlay_totem_held_size", 100);
	private static final Pref<Integer> BLINDNESS = Pref.integer("overlay_blindness_strength", 100);
	private static final Pref<Integer> DARKNESS = Pref.integer("overlay_darkness_strength", 100);

	private static final List<String> TOTEM_OWNERS = List.of("smalltotempop", "totemtweaks");
	private static final List<String> FOG_OWNERS =
		List.of("seethroughlava", "fogbegone", "no-fog-perfected", "clearvision");
	private static final boolean TOTEM_LEFT_TO_ANOTHER = anyLoaded(TOTEM_OWNERS);
	private static final boolean FOG_LEFT_TO_ANOTHER = anyLoaded(FOG_OWNERS);

	/** The farthest lava or powdered snow may be seen through, in blocks; past it the render distance limits the view. */
	private static final int MOST_SIGHT = 64;

	/** The fire overlay lowered all the way: its top a little under the middle of the screen. */
	private static final float FIRE_FULL_DROP = 0.6F;

	/** On Pandorical's page: three sections, by what the overlay is over. */
	public static void settings(ClientSettingsApi.Group group) {
		group.section("Overlays over your view", "Fire, water, frost and what you wear, drawn over the view; each starts as the game draws it", true)
			.number(FIRE_LOWERED.key, "Fire lowered", "How far down the flames over your view sit while you burn, in percent; 0 is vanilla's",
				0, 100, 5, FIRE_LOWERED::get, FIRE_LOWERED::set)
			.defaultsTo(0)
			.number(FIRE_OPACITY.key, "Fire opacity", "Percent; vanilla's is 90", 0, 100, 5, FIRE_OPACITY::get, FIRE_OPACITY::set)
			.defaultsTo(90)
			.toggle(FIRE_IMMUNE.key, "No fire when it can't hurt you", "No flames over your view with fire resistance, in creative, or anything else that keeps fire off you",
				FIRE_IMMUNE::get, FIRE_IMMUNE::set)
			.defaultsTo(false)
			.toggle(WATER.key, "Underwater overlay", "The dark, rippling texture over your view under water", WATER::get, WATER::set)
			.defaultsTo(true)
			.number(IN_BLOCK.key, "Inside a block", "How bright the block's texture is when your head is inside one, in percent; vanilla's is 10",
				0, 100, 5, IN_BLOCK::get, IN_BLOCK::set)
			.defaultsTo(10)
			.number(FREEZING.key, "Freezing opacity", "The frost around your view in powdered snow, at its strongest, in percent; it still takes as long to get there",
				0, 100, 5, FREEZING::get, FREEZING::set)
			.defaultsTo(100)
			.number(PORTAL.key, "Nether portal opacity", "The purple swirl while a nether portal takes you, at its strongest, in percent",
				0, 100, 5, PORTAL::get, PORTAL::set)
			.defaultsTo(100)
			.number(ELDER_OPACITY.key, "Elder guardian opacity", "The elder guardian's face when it curses you with mining fatigue, in percent",
				0, 100, 5, ELDER_OPACITY::get, ELDER_OPACITY::set)
			.defaultsTo(100)
			.number(ELDER_SCALE.key, "Elder guardian size", "Percent", 10, 100, 5, ELDER_SCALE::get, ELDER_SCALE::set)
			.defaultsTo(100)
			.number(WORN.key, "Worn overlay opacity", "A carved pumpkin, or anything else worn that covers your view, in percent",
				0, 100, 5, WORN::get, WORN::set)
			.defaultsTo(100)
			.strings(WORN_BY_ITEM.key, "Worn overlays", "What covers your view while something is on your head, each written as item -> a colour (#AARRGGBB) or a texture (minecraft:misc/pumpkinblur); this replaces the item's own",
				200, WORN_BY_ITEM::get, WORN_BY_ITEM::set)
			.defaultsTo(glassTints())
			.<List<String>>check(entries -> entries.stream().allMatch(entry -> parse(entry) != null)
				? null : "Write each as item -> #AARRGGBB, or item -> a texture such as minecraft:misc/pumpkinblur");
		group.section("Sight in lava, water and snow", "How far you see in them, and how far blindness and darkness close in", true)
			.number(LAVA_SIGHT.key, "Sight in lava", "In blocks; 0 is vanilla's, which sees 5 with fire resistance and 1 otherwise",
				0, MOST_SIGHT, 1, LAVA_SIGHT::get, LAVA_SIGHT::set)
			.defaultsTo(0)
			.enabledWhen(() -> !FOG_LEFT_TO_ANOTHER)
			.number(WATER_SIGHT.key, "Sight under water", "Percent of vanilla's; above 100 it is also clear the moment you dive in",
				100, 400, 25, WATER_SIGHT::get, WATER_SIGHT::set)
			.defaultsTo(100)
			.enabledWhen(() -> !FOG_LEFT_TO_ANOTHER)
			.number(POWDER_SNOW_SIGHT.key, "Sight in powdered snow", "In blocks; 0 is vanilla's 2",
				0, MOST_SIGHT, 1, POWDER_SNOW_SIGHT::get, POWDER_SNOW_SIGHT::set)
			.defaultsTo(0)
			.enabledWhen(() -> !FOG_LEFT_TO_ANOTHER)
			.toggle(SIGHT_ONLY_SAFE.key, "Farther sight only where it's safe", "Lava only when fire can't hurt you, water only with water breathing, conduit power or night vision, powdered snow only when it can't freeze you",
				SIGHT_ONLY_SAFE::get, SIGHT_ONLY_SAFE::set)
			.defaultsTo(true)
			.enabledWhen(() -> !FOG_LEFT_TO_ANOTHER)
			.number(BLINDNESS.key, "Blindness strength", "How far in the fog and dark of blindness close, in percent; 0 leaves the view clear",
				0, 100, 5, BLINDNESS::get, BLINDNESS::set)
			.defaultsTo(100)
			.enabledWhen(() -> !FOG_LEFT_TO_ANOTHER)
			.number(DARKNESS.key, "Darkness strength", "How far in the warden's pulsing darkness closes, in percent; 0 leaves the view clear",
				0, 100, 5, DARKNESS::get, DARKNESS::set)
			.defaultsTo(100)
			.enabledWhen(() -> !FOG_LEFT_TO_ANOTHER);
		group.section("Hand, totems and spyglass", "Your hand and what it holds, a totem's pop, the spyglass and the hotbar's cooldown", true)
			.toggle(HAND_HUD_HIDDEN.key, "Hand with the HUD hidden", "Your hand and what it holds stay in view when F1 hides the HUD",
				HAND_HUD_HIDDEN::get, HAND_HUD_HIDDEN::set)
			.defaultsTo(false)
			.number(HAND_INVISIBLE.key, "Hand while invisible", "How much of your own hand shows while you are invisible, in percent; vanilla shows none",
				0, 100, 5, HAND_INVISIBLE::get, HAND_INVISIBLE::set)
			.defaultsTo(0)
			.number(TOTEM.key, "Totem pop size", "The totem of undying that spins up your view when it saves you, in percent; 0 hides it",
				0, 100, 5, TOTEM::get, TOTEM::set)
			.defaultsTo(100)
			.enabledWhen(() -> !TOTEM_LEFT_TO_ANOTHER)
			.number(HELD_TOTEM.key, "Held totem size", "A totem of undying in your hand in first person, in percent; 0 hides it",
				0, 100, 5, HELD_TOTEM::get, HELD_TOTEM::set)
			.defaultsTo(100)
			.enabledWhen(() -> !TOTEM_LEFT_TO_ANOTHER)
			.number(SPYGLASS.key, "Spyglass opacity", "The scope's ring and what is around it, in percent", 0, 100, 5, SPYGLASS::get, SPYGLASS::set)
			.defaultsTo(100)
			.color(SPYGLASS_BACKGROUND.key, "Spyglass surround", "The colour around the scope", true, SPYGLASS_BACKGROUND::get, SPYGLASS_BACKGROUND::set)
			.defaultsTo(0xFF000000)
			.color(COOLDOWN.key, "Cooldown colour", "The shade over a hotbar item that cannot be used again yet", true, COOLDOWN::get, COOLDOWN::set)
			.defaultsTo(0x7FFFFFFF);
	}

	private static boolean anyLoaded(List<String> mods) {
		return mods.stream().anyMatch(net.fabricmc.loader.api.FabricLoader.getInstance()::isModLoaded);
	}

	private static float percent(Pref<Integer> pref) {
		return Math.clamp(pref.get(), 0, 100) / 100F;
	}

	/** Whether to draw the flames over the view of someone burning. */
	public static boolean showFire() {
		if (!FIRE_IMMUNE.get()) return true;
		LocalPlayer player = Minecraft.getInstance().player;
		return player == null || !fireCannotHurt(player);
	}

	private static boolean fireCannotHurt(LocalPlayer player) {
		return player.hasEffect(MobEffects.FIRE_RESISTANCE) || player.isCreative() || player.fireImmune();
	}

	/** How big the totem's pop is drawn, as a fraction of vanilla's; 0 draws none. */
	public static float totemScale() {
		return TOTEM_LEFT_TO_ANOTHER ? 1F : percent(TOTEM);
	}

	/** How far to see in lava, in blocks, or 0 to leave vanilla's fog alone. */
	public static int lavaSight(Entity viewer) {
		if (FOG_LEFT_TO_ANOTHER || viewer.isSpectator() || !(viewer instanceof LocalPlayer player)) return 0;
		if (SIGHT_ONLY_SAFE.get() && !fireCannotHurt(player)) return 0;
		return Math.clamp(LAVA_SIGHT.get(), 0, MOST_SIGHT);
	}

	/** How far to see in powdered snow, in blocks, or 0 to leave vanilla's fog alone. */
	public static int powderSnowSight(Entity viewer) {
		if (FOG_LEFT_TO_ANOTHER || viewer.isSpectator() || !(viewer instanceof LocalPlayer player)) return 0;
		if (SIGHT_ONLY_SAFE.get() && player.canFreeze() && !player.isCreative()) return 0;
		return Math.clamp(POWDER_SNOW_SIGHT.get(), 0, MOST_SIGHT);
	}

	/** How big a held totem is drawn in first person, as a fraction of vanilla's; 1 for anything else. */
	public static float heldScale(ItemStack held) {
		if (TOTEM_LEFT_TO_ANOTHER || !held.has(DataComponents.DEATH_PROTECTION)) return 1F;
		return percent(HELD_TOTEM);
	}

	/** How strongly blindness closes in, from 0, none, to 1, vanilla's. */
	public static float blindness() {
		return FOG_LEFT_TO_ANOTHER ? 1F : percent(BLINDNESS);
	}

	/** How strongly the warden's darkness closes in, from 0, none, to 1, vanilla's. */
	public static float darkness() {
		return FOG_LEFT_TO_ANOTHER ? 1F : percent(DARKNESS);
	}

	/** How strongly an effect is felt in the view: blindness and darkness as chosen, any other fully. */
	public static float effectStrength(Holder<MobEffect> effect) {
		if (effect.is(MobEffects.BLINDNESS)) return blindness();
		if (effect.is(MobEffects.DARKNESS)) return darkness();
		return 1F;
	}

	/** How strongly a fog layer closes in: blindness's and darkness's as chosen, any other's fully. */
	public static float effectFogStrength(FogEnvironment environment) {
		if (environment instanceof BlindnessFogEnvironment) return blindness();
		if (environment instanceof DarknessFogEnvironment) return darkness();
		return 1F;
	}

	/** {@code fog} moved to {@code without}, by all of it at {@code strength} 0 and none at 1. */
	public static void blend(FogData fog, FogData without, float strength) {
		fog.environmentalStart = Mth.lerp(strength, without.environmentalStart, fog.environmentalStart);
		fog.environmentalEnd = Mth.lerp(strength, without.environmentalEnd, fog.environmentalEnd);
		fog.skyEnd = Mth.lerp(strength, without.skyEnd, fog.skyEnd);
		fog.cloudEnd = Mth.lerp(strength, without.cloudEnd, fog.cloudEnd);
	}

	/** Fog that starts at {@code start} and hides everything past {@code end}, sky and clouds included. */
	public static void seeTo(FogData fog, float start, float end) {
		fog.environmentalStart = start;
		fog.environmentalEnd = end;
		fog.skyEnd = end;
		fog.cloudEnd = end;
	}

	/** How many times vanilla's full sight under water to see, or 1 to leave vanilla's fog alone. */
	public static float waterSight(Entity viewer) {
		if (FOG_LEFT_TO_ANOTHER || WATER_SIGHT.get() <= 100 || !(viewer instanceof LocalPlayer player)) return 1F;
		if (SIGHT_ONLY_SAFE.get() && !(MobEffectUtil.hasWaterBreathing(player) || player.hasEffect(MobEffects.NIGHT_VISION))) return 1F;
		return Math.clamp(WATER_SIGHT.get(), 100, 400) / 100F;
	}

	/** How far down to draw the fire overlay, in the overlay's own units. */
	public static float fireDrop() {
		return percent(FIRE_LOWERED) * FIRE_FULL_DROP;
	}

	/** The fire overlay's colour, vanilla's white at the chosen opacity. */
	public static int fireColor() {
		return ARGB.white(percent(FIRE_OPACITY));
	}

	public static boolean showWater() {
		return WATER.get();
	}

	/** The colour the inside of a block is drawn in over the view: grey, opaque, as bright as chosen. */
	public static int inBlockColor() {
		return ARGB.colorFromFloat(1F, percent(IN_BLOCK), percent(IN_BLOCK), percent(IN_BLOCK));
	}

	public static float wornOpacity() {
		return percent(WORN);
	}

	/** What one item worn on the head lays over the view: a colour across the screen, or a texture stretched over it. */
	public record WornOverlay(@Nullable Integer color, @Nullable Identifier texture) {}

	/**
	 * Stained glass tints the view its own colour, a little, and tinted glass darkens it: vanilla's
	 * dye colours, white to black in the game's own order, kept here since dyes no longer carry them.
	 */
	private static List<String> glassTints() {
		String[] dyes = {"F9FFFE", "F9801D", "C74EBD", "3AB3DA", "FED83D", "80C71F", "F38BAA", "474F52",
			"9D9D97", "169C9C", "8932B8", "3C44AA", "835432", "5E7C16", "B02E26", "1D1D21"};
		List<Item> glass = Items.STAINED_GLASS.asList();
		List<String> tints = new ArrayList<>();
		for (int i = 0; i < glass.size(); i++) {
			tints.add(BuiltInRegistries.ITEM.getKey(glass.get(i)) + " -> #60" + dyes[i]);
		}
		tints.add(BuiltInRegistries.ITEM.getKey(Items.TINTED_GLASS) + " -> #B0161219");
		return List.copyOf(tints);
	}

	private record Entry(Identifier item, WornOverlay overlay) {}

	private static @Nullable Entry parse(String entry) {
		int arrow = entry.indexOf("->");
		if (arrow < 0) return null;
		Identifier item = Identifier.tryParse(entry.substring(0, arrow).strip());
		String overlay = entry.substring(arrow + 2).strip();
		if (item == null || overlay.isEmpty()) return null;
		if (overlay.startsWith("#")) {
			Integer color = Colors.parse(overlay, true);
			return color == null ? null : new Entry(item, new WornOverlay(color, null));
		}
		Identifier texture = Identifier.tryParse(overlay);
		return texture == null ? null : new Entry(item, new WornOverlay(null, texture.withPath(path -> "textures/" + path + ".png")));
	}

	private static List<String> parsedFrom = List.of();
	private static Map<Identifier, WornOverlay> byItem = Map.of();

	/** What {@code worn} lays over the view by the player's own list, or null to leave it to the item. */
	public static @Nullable WornOverlay wornOverlay(ItemStack worn) {
		if (worn.isEmpty()) return null;
		List<String> entries = WORN_BY_ITEM.get();
		if (entries != parsedFrom) {
			Map<Identifier, WornOverlay> parsed = new HashMap<>();
			for (String entry : entries) {
				Entry read = parse(entry);
				if (read != null) parsed.put(read.item, read.overlay);
			}
			byItem = parsed;
			parsedFrom = entries;
		}
		return byItem.get(BuiltInRegistries.ITEM.getKey(worn.getItem()));
	}

	public static float spyglassOpacity() {
		return percent(SPYGLASS);
	}

	/** The colour around the scope, its own alpha times the scope's opacity. */
	public static int spyglassBackground() {
		int argb = SPYGLASS_BACKGROUND.get();
		return ARGB.color(Math.round(ARGB.alpha(argb) * spyglassOpacity()), argb);
	}

	public static float freezingOpacity() {
		return percent(FREEZING);
	}

	public static float portalOpacity() {
		return percent(PORTAL);
	}

	public static float elderGuardianOpacity() {
		return percent(ELDER_OPACITY);
	}

	public static float elderGuardianScale() {
		return Math.clamp(ELDER_SCALE.get(), 10, 100) / 100F;
	}

	public static int cooldownColor() {
		return COOLDOWN.get();
	}

	public static boolean handWithHudHidden() {
		return HAND_HUD_HIDDEN.get();
	}

	/** How much of your hand shows while invisible; 0 is none, as vanilla draws it. */
	public static float handWhileInvisible() {
		return percent(HAND_INVISIBLE);
	}
}
