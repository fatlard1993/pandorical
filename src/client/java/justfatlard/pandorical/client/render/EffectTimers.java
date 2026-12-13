package justfatlard.pandorical.client.render;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import justfatlard.pandorical.client.api.ClientSettingsApi;
import justfatlard.pandorical.client.settings.ClientPrefs;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.Holder;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;

/**
 * A bar on each status effect, on the HUD and in the inventory's effect list, showing how much of
 * the effect is left. Its colour, which effects get one, and where it sits in the effect's frame
 * on each screen are the player's to set, under Pandorical's client settings.
 *
 * <p>An effect does not keep the duration it started with, so the full bar is the longest duration
 * seen for that effect on the local player since it was last applied: forgotten when the effect is
 * gone, started over when its duration jumps up (applied again or extended), and cleared on
 * disconnect, and started over when the effect's level changes. A beacon renews its effects every
 * four seconds, so by default a beacon effect's bar shows only once it has gone unrenewed longer
 * than that, which is once the player has left the beacon; the player can have them always or never.
 *
 * <p>On the HUD each effect icon can also carry its time left and its level as text, drawn over the
 * icon. The inventory's list already writes both, so it gets none.
 */
public final class EffectTimers {
	private EffectTimers() {}

	/** How far a duration has to rise between ticks to count as applied again rather than resynced. */
	private static final int REAPPLIED = 20;
	/** A beacon renews every 80 ticks; past this unrenewed, the player has left it. */
	private static final int BEACON_LEFT = 90;

	private static final Pref<Boolean> ON = Pref.bool("effect_timers", true);
	private static final Pref<String> COLORS = Pref.string("effect_timers_colors", "effect");
	private static final Pref<Integer> GOOD = Pref.integer("effect_timers_good", 0x80FFFFFF);
	private static final Pref<Integer> BAD = Pref.integer("effect_timers_bad", 0x80FFFFFF);
	private static final Pref<Integer> NEUTRAL = Pref.integer("effect_timers_neutral", 0x80FFFFFF);
	private static final Pref<Integer> TRACK = Pref.integer("effect_timers_track", 0x80000000);
	private static final Pref<Integer> HIDE_ABOVE = Pref.integer("effect_timers_hide_above", 0);
	/** Which beacon effects get a bar: "always", "left" (once the player has left the beacon), or "never". */
	private static final Pref<String> BEACON = Pref.string("effect_timers_beacon_mode", "left");

	private static final Pref<Boolean> TEXT = Pref.bool("effect_timers_text", true);
	private static final Pref<String> TEXT_STYLE = Pref.string("effect_timers_text_style", "compact");
	private static final Pref<Boolean> TEXT_INFINITE = Pref.bool("effect_timers_text_infinite", true);
	private static final Pref<Boolean> TEXT_LEVEL = Pref.bool("effect_timers_text_level", true);
	private static final Pref<Integer> TEXT_COLOR = Pref.integer("effect_timers_text_color", 0x99FFFFFF);
	private static final Pref<Boolean> TEXT_SHADOW = Pref.bool("effect_timers_text_shadow", true);
	private static final Pref<String> TEXT_BEACON = Pref.string("effect_timers_text_beacon", "always");

	/** Where the bar sits in an effect's frame, for one screen. */
	private record Layout(Pref<Boolean> on, Pref<String> direction, Pref<Boolean> farEdge, Pref<Integer> thickness,
			Pref<Integer> padding, Pref<Integer> along, Pref<Integer> across) {
		static Layout of(String place, int padding, int across) {
			String key = "effect_timers_" + place + "_";
			return new Layout(Pref.bool(key + "on", true), Pref.string(key + "direction", "right"),
				Pref.bool(key + "far_edge", true), Pref.integer(key + "thickness", 1), Pref.integer(key + "padding", padding),
				Pref.integer(key + "along", 0), Pref.integer(key + "across", across));
		}
	}

	private static final Layout HUD = Layout.of("hud", 3, 2);
	private static final Layout INVENTORY = Layout.of("inventory", 4, 3);

	/** Per effect on the local player: the full bar's duration, the duration last seen, and its level. */
	private static final class Seen {
		int longest;
		int last;
		int amplifier;

		Seen(int duration, int amplifier) {
			longest = duration;
			last = duration;
			this.amplifier = amplifier;
		}
	}

	private static final Map<Holder<MobEffect>, Seen> seen = new HashMap<>();

	public static void register() {
		takeStatusEffectBarsSettings();
		ClientTickEvents.END_CLIENT_TICK.register(EffectTimers::tick);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> seen.clear());
	}

	/** On Pandorical's page: the bars, where they go, and the text, each a section, the switch at the top of the first. */
	public static void settings(ClientSettingsApi.Group group) {
		group.section("Effect timers", "How the bars look and which effects get one", true)
			.toggle(ON.key, "Effect timers", "A bar on each effect icon showing how long it has left", ON::get, ON::set)
			.defaultsTo(true);

		Map<String, String> colors = new LinkedHashMap<>();
		colors.put("effect", "The effect's own");
		colors.put("category", "Good, bad or neutral");
		colors.put("custom", "Your own");
		colors.put("time", "By time left: green to red");
		group.choice(COLORS.key, "Bar colour", "Good, bad or neutral is green, red or blue, as the effect's tooltip", colors, COLORS::get, COLORS::set)
			.defaultsTo("effect").enabledWhen(ON::get);
		color(group, GOOD, "Good effects' colour");
		color(group, BAD, "Bad effects' colour");
		color(group, NEUTRAL, "Neutral effects' colour");
		group.color(TRACK.key, "Background", "Behind the part of the bar that has run out", true, TRACK::get, TRACK::set)
			.defaultsTo(TRACK.fallback).enabledWhen(ON::get)
			.number(HIDE_ABOVE.key, "Hide with more left than", "Seconds; 0 shows every bar", 0, 3600, 5, HIDE_ABOVE::get, HIDE_ABOVE::set)
			.defaultsTo(0).enabledWhen(ON::get)
			.choice(BEACON.key, "Beacon effects get a bar", "A beacon renews its effects every four seconds while you are in its range", beaconModes(), BEACON::get, BEACON::set)
			.defaultsTo("left").enabledWhen(ON::get);

		layout(group, HUD, "Effect timers on the HUD", "Beside the hotbar's effect icons, in their 24 pixel frames");
		layout(group, INVENTORY, "Effect timers in the inventory", "In the effect list beside your inventory, along each entry");

		Map<String, String> styles = new LinkedHashMap<>();
		styles.put("compact", "Compact: 45, 1m, 2h");
		styles.put("clock", "Clock: 0:45, 1:30, 1:02:03");
		styles.put("seconds", "Seconds: 45s, 90s");
		java.util.function.BooleanSupplier text = TEXT::get;
		group.section("Effect timers: text", "Time left and level written over the HUD's effect icons; the inventory already writes both", true)
			.toggle(TEXT.key, "Time left as text", "Under each HUD effect icon, whether or not it has a bar", TEXT::get, TEXT::set)
			.defaultsTo(true)
			.choice(TEXT_STYLE.key, "Text style", "How the time left is written", styles, TEXT_STYLE::get, TEXT_STYLE::set)
			.defaultsTo("compact").enabledWhen(text)
			.toggle(TEXT_INFINITE.key, "Infinite effects", "Written as \u221E; bars never show on them", TEXT_INFINITE::get, TEXT_INFINITE::set)
			.defaultsTo(true).enabledWhen(text)
			.choice(TEXT_BEACON.key, "Beacon effects get text", "Which beacon effects get text, apart from the bars' choice", beaconModes(), TEXT_BEACON::get, TEXT_BEACON::set)
			.defaultsTo("always").enabledWhen(text)
			.toggle(TEXT_LEVEL.key, "Level as a numeral", "II to X in the icon's top corner, ** above X; shown even with the time off", TEXT_LEVEL::get, TEXT_LEVEL::set)
			.defaultsTo(true)
			.color(TEXT_COLOR.key, "Text colour", "Of both the time and the level", true, TEXT_COLOR::get, TEXT_COLOR::set)
			.defaultsTo(TEXT_COLOR.fallback).enabledWhen(() -> TEXT.get() || TEXT_LEVEL.get())
			.toggle(TEXT_SHADOW.key, "Text shadow", "", TEXT_SHADOW::get, TEXT_SHADOW::set)
			.defaultsTo(true).enabledWhen(() -> TEXT.get() || TEXT_LEVEL.get());
	}

	private static Map<String, String> beaconModes() {
		Map<String, String> modes = new LinkedHashMap<>();
		modes.put("always", "Always");
		modes.put("left", "Once you have left the beacon");
		modes.put("never", "Never");
		return modes;
	}

	private static void color(ClientSettingsApi.Group group, Pref<Integer> pref, String label) {
		group.color(pref.key, label, "When the bar colour is your own", true, pref::get, pref::set)
			.defaultsTo(pref.fallback).enabledWhen(() -> ON.get() && COLORS.get().equals("custom"));
	}

	private static void layout(ClientSettingsApi.Group group, Layout layout, String title, String description) {
		Map<String, String> directions = new LinkedHashMap<>();
		directions.put("right", "Left to right");
		directions.put("left", "Right to left");
		directions.put("up", "Bottom to top");
		directions.put("down", "Top to bottom");
		java.util.function.BooleanSupplier shown = () -> ON.get() && layout.on().get();
		group.section(title, description, true)
			.toggle(layout.on().key, "Shown", "", layout.on()::get, layout.on()::set)
			.defaultsTo(true).enabledWhen(ON::get)
			.choice(layout.direction().key, "Runs out", "The way the bar empties", directions, layout.direction()::get, layout.direction()::set)
			.defaultsTo("right").enabledWhen(shown)
			.toggle(layout.farEdge().key, "Along the far edge", "The bottom, or the right for an upright bar; off for the top or left", layout.farEdge()::get, layout.farEdge()::set)
			.defaultsTo(true).enabledWhen(shown)
			.number(layout.thickness().key, "Thickness", "Pixels", 1, 16, 1, layout.thickness()::get, layout.thickness()::set)
			.defaultsTo(layout.thickness().fallback).enabledWhen(shown)
			.number(layout.padding().key, "Padding", "Pixels kept clear at each end", 0, 32, 1, layout.padding()::get, layout.padding()::set)
			.defaultsTo(layout.padding().fallback).enabledWhen(shown)
			.number(layout.along().key, "Shift along", "Pixels along the bar", -64, 64, 1, layout.along()::get, layout.along()::set)
			.defaultsTo(0).enabledWhen(shown)
			.number(layout.across().key, "Shift in from the edge", "Pixels", -64, 64, 1, layout.across()::get, layout.across()::set)
			.defaultsTo(layout.across().fallback).enabledWhen(shown);
	}

	public static boolean active() {
		return ON.get();
	}

	/** Effects are followed while either the bars or the text could ask about them. */
	private static boolean tracking() {
		return ON.get() || TEXT.get() || TEXT_LEVEL.get();
	}

	/** Whether a beacon effect is shown under this beacon choice; any other effect always is. */
	private static boolean beaconShown(MobEffectInstance effect, String mode) {
		if (!effect.isAmbient()) return true;
		return switch (mode) {
			case "always" -> true;
			case "never" -> false;
			default -> {
				if (effect.isInfiniteDuration()) yield false;
				Seen timer = see(effect);
				yield timer.longest - effect.getDuration() >= BEACON_LEFT;
			}
		};
	}

	/**
	 * How much of this effect is left, from 0 to 1, or -1 when it gets no bar: infinite, a beacon's
	 * still being renewed, more left than the player wants shown, or the feature off.
	 */
	public static float fraction(MobEffectInstance effect) {
		if (!active() || effect.isInfiniteDuration()) return -1.0F;
		int hideAbove = HIDE_ABOVE.get();
		if (hideAbove > 0 && effect.getDuration() > hideAbove * 20) return -1.0F;
		Seen timer = see(effect);
		if (timer.longest <= 0) return -1.0F;
		if (!beaconShown(effect, BEACON.get())) return -1.0F;
		return Math.clamp((float) effect.getDuration() / timer.longest, 0.0F, 1.0F);
	}

	/** The bar for a HUD effect whose 24px frame is drawn at {@code x, y}. */
	public static void drawHud(GuiGraphicsExtractor graphics, MobEffectInstance effect, int x, int y) {
		draw(graphics, effect, HUD, x, y, 24, 24);
	}

	/** The bar for an inventory effect whose entry, {@code width} wide and 32 high, is drawn at {@code x, y}. */
	public static void drawInventory(GuiGraphicsExtractor graphics, MobEffectInstance effect, int x, int y, int width) {
		draw(graphics, effect, INVENTORY, x, y, width, 32);
	}

	/**
	 * Measured along the bar and across it, then turned to the screen: an upright bar's length runs
	 * down the frame, and its thickness across it.
	 */
	private static void draw(GuiGraphicsExtractor graphics, MobEffectInstance effect, Layout layout, int x, int y, int width, int height) {
		if (!layout.on().get()) return;
		float left = fraction(effect);
		if (left < 0.0F) return;

		String direction = layout.direction().get();
		boolean upright = direction.equals("up") || direction.equals("down");
		boolean backwards = direction.equals("left") || direction.equals("up");
		int length = upright ? height : width;
		int breadth = upright ? width : height;

		int start = layout.along().get() + layout.padding().get();
		int end = layout.along().get() + length - layout.padding().get();
		if (end <= start) return;
		int filled = Math.round((end - start) * left);
		int thickness = layout.thickness().get();
		int near = layout.farEdge().get() ? breadth - layout.across().get() - thickness : layout.across().get();

		int fullFrom = backwards ? end - filled : start;
		int fullTo = backwards ? end : start + filled;
		fill(graphics, upright, x, y, start, end, near, near + thickness, TRACK.get());
		if (filled > 0) fill(graphics, upright, x, y, fullFrom, fullTo, near, near + thickness, colorOf(effect, left));
	}

	/**
	 * The text over a HUD effect whose 24px frame is drawn at {@code x, y}, drawn after its icon:
	 * the time left centred under the icon, and its level in the top right corner.
	 */
	public static void drawHudText(GuiGraphicsExtractor graphics, MobEffectInstance effect, int x, int y) {
		boolean time = TEXT.get();
		boolean level = TEXT_LEVEL.get();
		if (!time && !level) return;
		Font font = Minecraft.getInstance().font;
		int color = TEXT_COLOR.get();
		boolean shadow = TEXT_SHADOW.get();
		if (time) {
			String left = timeText(effect);
			if (left != null) graphics.text(font, left, x + 13 - font.width(left) / 2, y + 14, color, shadow);
		}
		if (level) {
			String numeral = levelText(effect.getAmplifier());
			if (numeral != null) graphics.text(font, numeral, x + 22 - font.width(numeral), y + 3, color, shadow);
		}
	}

	/** The time left written for this effect under the player's text settings, or null when it gets none. */
	public static String timeText(MobEffectInstance effect) {
		if (!TEXT.get()) return null;
		if (!beaconShown(effect, TEXT_BEACON.get())) return null;
		if (effect.isInfiniteDuration()) return TEXT_INFINITE.get() ? I18n.get("effect.duration.infinite") : null;
		return timeText(effect.getDuration(), TEXT_STYLE.get());
	}

	/**
	 * A duration in ticks, written in a style: "compact" is bare seconds under a minute, then whole
	 * minutes ("1m"), then whole hours ("2h"); "clock" is 0:45, 1:30 or 1:02:03; "seconds" is 90s.
	 */
	public static String timeText(int ticks, String style) {
		int seconds = Math.max(0, ticks) / 20;
		return switch (style) {
			case "clock" -> seconds >= 3600
				? String.format("%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
				: String.format("%d:%02d", seconds / 60, seconds % 60);
			case "seconds" -> seconds + "s";
			default -> seconds >= 3600 ? seconds / 3600 + "h" : seconds >= 60 ? seconds / 60 + "m" : String.valueOf(seconds);
		};
	}

	/** An amplifier's level as a numeral, II to X, "**" above that, or null for the first level. */
	public static String levelText(int amplifier) {
		if (amplifier < 1) return null;
		return amplifier < 10 ? I18n.get("enchantment.level." + (amplifier + 1)) : "**";
	}

	/** The bar colour for a fraction left under "By time left": green when full, through yellow, to red when empty. */
	public static int timeColor(float left) {
		return Mth.hsvToArgb(Math.clamp(left, 0.0F, 1.0F) / 3.0F, 1.0F, 1.0F, 255);
	}

	private static void fill(GuiGraphicsExtractor graphics, boolean upright, int x, int y, int from, int to, int near, int far, int color) {
		if (upright) graphics.fill(x + near, y + from, x + far, y + to, color);
		else graphics.fill(x + from, y + near, x + to, y + far, color);
	}

	private static int colorOf(MobEffectInstance effect, float left) {
		MobEffect type = effect.getEffect().value();
		return switch (COLORS.get()) {
			case "time" -> timeColor(left);
			case "category" -> {
				net.minecraft.network.chat.TextColor rgb = net.minecraft.network.chat.TextColor.fromLegacyFormat(type.getCategory().getTooltipFormatting());
				yield ARGB.opaque(rgb == null ? 0xFFFFFF : rgb.getValue());
			}
			case "custom" -> switch (type.getCategory()) {
				case BENEFICIAL -> GOOD.get();
				case HARMFUL -> BAD.get();
				default -> NEUTRAL.get();
			};
			default -> ARGB.opaque(type.getColor());
		};
	}

	private static Seen see(MobEffectInstance effect) {
		int duration = effect.getDuration();
		int amplifier = effect.getAmplifier();
		Seen timer = seen.get(effect.getEffect());
		if (timer == null) {
			timer = new Seen(duration, amplifier);
			seen.put(effect.getEffect(), timer);
		} else if (duration > timer.longest || duration > timer.last + REAPPLIED || amplifier != timer.amplifier) {
			timer.longest = duration;
			timer.last = duration;
			timer.amplifier = amplifier;
		} else {
			timer.last = duration;
		}
		return timer;
	}

	private static void tick(Minecraft client) {
		if (client.player == null || !tracking()) {
			seen.clear();
			return;
		}
		Map<Holder<MobEffect>, MobEffectInstance> effects = client.player.getActiveEffectsMap();
		seen.keySet().removeIf(effect -> {
			MobEffectInstance instance = effects.get(effect);
			return instance == null || instance.isInfiniteDuration();
		});
		for (MobEffectInstance effect : effects.values()) {
			if (!effect.isInfiniteDuration()) see(effect);
		}
	}

	/**
	 * A player moving over from Status Effect Bars keeps the bars they had set up: its config is
	 * read once, into these settings, the first time Pandorical finds it.
	 */
	private static void takeStatusEffectBarsSettings() {
		if (ClientPrefs.getBoolean("effect_timers_taken", false)) return;
		Path file = FabricLoader.getInstance().getConfigDir().resolve("status-effect-bars.json");
		if (!Files.exists(file)) return;
		try (Reader reader = Files.newBufferedReader(file)) {
			JsonObject config = JsonParser.parseReader(reader).getAsJsonObject();
			take(config, "colorMode", JsonElement::getAsString, mode -> COLORS.set(switch (mode) {
				case "CATEGORY_COLOR" -> "category";
				case "CUSTOM" -> "custom";
				default -> "effect";
			}));
			take(config, "backgroundColor", JsonElement::getAsInt, TRACK::set);
			take(config, "beneficialForegroundColor", JsonElement::getAsInt, GOOD::set);
			take(config, "harmfulForegroundColor", JsonElement::getAsInt, BAD::set);
			take(config, "neutralForegroundColor", JsonElement::getAsInt, NEUTRAL::set);
			take(config, "maxRemainingDuration", JsonElement::getAsLong,
				ticks -> HIDE_ABOVE.set(ticks >= 3600L * 20 ? 0 : (int) Math.max(1, ticks / 20)));
			takeLayout(config, "hudLayout", HUD);
			takeLayout(config, "inventoryLayout", INVENTORY);
			justfatlard.pandorical.Pandorical.LOGGER.info("[pandorical] effect timers took their look from {}", file.getFileName());
		} catch (IOException | RuntimeException e) {
			justfatlard.pandorical.Pandorical.LOGGER.warn("[pandorical] could not read {}; effect timers keep their own defaults", file.getFileName(), e);
		}
		ClientPrefs.set("effect_timers_taken", true);
	}

	private static void takeLayout(JsonObject config, String name, Layout layout) {
		if (!(config.get(name) instanceof JsonObject place)) return;
		take(place, "enabled", JsonElement::getAsBoolean, layout.on()::set);
		take(place, "direction", JsonElement::getAsString, direction -> layout.direction().set(switch (direction) {
			case "RIGHT_TO_LEFT" -> "left";
			case "BOTTOM_TO_TOP" -> "up";
			case "TOP_TO_BOTTOM" -> "down";
			default -> "right";
		}));
		take(place, "relativeToEnd", JsonElement::getAsBoolean, layout.farEdge()::set);
		take(place, "thickness", JsonElement::getAsInt, layout.thickness()::set);
		take(place, "collinearPadding", JsonElement::getAsInt, layout.padding()::set);
		take(place, "collinearOffset", JsonElement::getAsInt, layout.along()::set);
		take(place, "orthogonalOffset", JsonElement::getAsInt, layout.across()::set);
	}

	private static <T> void take(JsonObject config, String name, Function<JsonElement, T> read, java.util.function.Consumer<T> into) {
		JsonElement value = config.get(name);
		if (value != null && value.isJsonPrimitive()) into.accept(read.apply(value));
	}

	/** One stored setting, read from the preferences file once and kept, since bars ask every frame. */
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

		static Pref<Integer> integer(String key, int fallback) {
			return new Pref<>(key, fallback, Integer::parseInt);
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
