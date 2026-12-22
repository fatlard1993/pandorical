package justfatlard.pandorical.rules;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import justfatlard.pandorical.api.WorldRulesApi;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedDataType;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Optional;

/** Which small rules of the world are on, for the mixins to read live. See {@link WorldRulesApi}. */
public final class WorldRules implements WorldRulesApi {
	public static final WorldRules INSTANCE = new WorldRules();

	private WorldRules() {}

	public static final int MOST_RAIN_TICKS = 8;
	public static final int DEFAULT_RAIN_TICKS = 1;
	public static final int DEFAULT_UNATTENDED_PERCENT = 75;
	public static final int DEFAULT_REQUEST_SECONDS = 60;
	public static final int FEWEST_REQUEST_SECONDS = 10;
	public static final int MOST_REQUEST_SECONDS = 600;

	private static volatile boolean rainByDefault = false;
	private static volatile boolean unattendedByDefault = false;
	private static volatile boolean wearAnythingByDefault = false;
	private static volatile boolean tooExpensiveByDefault = true;

	@Override
	public void rainGrowth(boolean byDefault) {
		rainByDefault = byDefault;
	}

	@Override
	public void unattendedKillXp(boolean byDefault) {
		unattendedByDefault = byDefault;
	}

	@Override
	public void wornAsGold(java.util.function.Predicate<ItemStack> isGold) {
		WornGold.add(isGold);
	}

	@Override
	public void wornAs(java.util.function.Function<ItemStack, java.util.List<ItemStack>> countsAs) {
		WornAs.add(countsAs);
	}

	@Override
	public void wearAnything(boolean byDefault) {
		wearAnythingByDefault = byDefault;
	}

	@Override
	public void tooExpensive(boolean byDefault) {
		tooExpensiveByDefault = byDefault;
	}

	public static boolean rainGrowth(MinecraftServer server) {
		Boolean chosen = Choices.get(server).rain;
		return chosen != null ? chosen : rainByDefault;
	}

	public static int rainTicks(MinecraftServer server) {
		Integer chosen = Choices.get(server).rainTicks;
		return chosen != null ? chosen : DEFAULT_RAIN_TICKS;
	}

	public static boolean unattendedKillXp(MinecraftServer server) {
		Boolean chosen = Choices.get(server).unattended;
		return chosen != null ? chosen : unattendedByDefault;
	}

	public static int unattendedPercent(MinecraftServer server) {
		Integer chosen = Choices.get(server).unattendedPercent;
		return chosen != null ? chosen : DEFAULT_UNATTENDED_PERCENT;
	}

	public static boolean wearAnything(MinecraftServer server) {
		Boolean chosen = Choices.get(server).wearAnything;
		return chosen != null ? chosen : wearAnythingByDefault;
	}

	public static void chooseWearAnything(MinecraftServer server, boolean on) {
		Choices choices = Choices.get(server);
		choices.wearAnything = on;
		choices.setDirty();
	}

	/** Whether an anvil refuses work of 40 levels or more, as vanilla does. */
	public static boolean tooExpensive(MinecraftServer server) {
		Boolean chosen = Choices.get(server).tooExpensive;
		return chosen != null ? chosen : tooExpensiveByDefault;
	}

	public static void chooseTooExpensive(MinecraftServer server, boolean on) {
		Choices choices = Choices.get(server);
		choices.tooExpensive = on;
		choices.setDirty();
	}

	/** Whether the hat list names the only items that may be worn, rather than the ones that may not. */
	public static boolean hatListAllows(MinecraftServer server) {
		Boolean chosen = Choices.get(server).hatListAllows;
		return chosen != null && chosen;
	}

	public static void chooseHatListAllows(MinecraftServer server, boolean allows) {
		Choices choices = Choices.get(server);
		choices.hatListAllows = allows;
		choices.setDirty();
	}

	public static List<String> hatList(MinecraftServer server) {
		List<String> chosen = Choices.get(server).hatList;
		return chosen != null ? chosen : List.of();
	}

	public static void chooseHatList(MinecraftServer server, List<String> entries) {
		Choices choices = Choices.get(server);
		choices.hatList = List.copyOf(entries);
		choices.setDirty();
	}

	public static boolean hatShiftClick(MinecraftServer server) {
		Boolean chosen = Choices.get(server).hatShiftClick;
		return chosen != null && chosen;
	}

	public static void chooseHatShiftClick(MinecraftServer server, boolean on) {
		Choices choices = Choices.get(server);
		choices.hatShiftClick = on;
		choices.setDirty();
	}

	public static boolean hatMobs(MinecraftServer server) {
		Boolean chosen = Choices.get(server).hatMobs;
		return chosen != null && chosen;
	}

	public static void chooseHatMobs(MinecraftServer server, boolean on) {
		Choices choices = Choices.get(server);
		choices.hatMobs = on;
		choices.setDirty();
	}

	/**
	 * Whether a stack that is not made for the head may go on one: the rule is on, and the hat list,
	 * as an allow list or a block list, lets it.
	 */
	public static boolean wearable(@Nullable MinecraftServer server, ItemStack stack) {
		if (server == null || stack.isEmpty() || !wearAnything(server)) return false;
		return ItemList.of(hatList(server)).matches(stack) == hatListAllows(server);
	}

	public static int requestSeconds(MinecraftServer server) {
		Integer chosen = Choices.get(server).requestSeconds;
		return chosen != null ? chosen : DEFAULT_REQUEST_SECONDS;
	}

	public static void chooseRainGrowth(MinecraftServer server, boolean on) {
		Choices choices = Choices.get(server);
		choices.rain = on;
		choices.setDirty();
	}

	public static void chooseRainTicks(MinecraftServer server, int ticks) {
		Choices choices = Choices.get(server);
		choices.rainTicks = Math.clamp(ticks, 0, MOST_RAIN_TICKS);
		choices.setDirty();
	}

	public static void chooseUnattendedKillXp(MinecraftServer server, boolean on) {
		Choices choices = Choices.get(server);
		choices.unattended = on;
		choices.setDirty();
	}

	public static void chooseUnattendedPercent(MinecraftServer server, int percent) {
		Choices choices = Choices.get(server);
		choices.unattendedPercent = Math.clamp(percent, 0, 100);
		choices.setDirty();
	}

	public static void chooseRequestSeconds(MinecraftServer server, int seconds) {
		Choices choices = Choices.get(server);
		choices.requestSeconds = Math.clamp(seconds, FEWEST_REQUEST_SECONDS, MOST_REQUEST_SECONDS);
		choices.setDirty();
	}

	/** An op's choices about these rules, kept with the world. Each is null until an op has chosen. */
	static final class Choices extends SavedData {
		private record Stored(Optional<Boolean> rain, Optional<Integer> rainTicks, Optional<Boolean> unattended,
				Optional<Integer> unattendedPercent, Optional<Integer> requestSeconds, Optional<Boolean> wearAnything,
				Optional<Boolean> hatListAllows, Optional<List<String>> hatList, Optional<Boolean> hatShiftClick,
				Optional<Boolean> hatMobs, Optional<Boolean> tooExpensive) {
			static final Codec<Stored> CODEC = RecordCodecBuilder.create(instance -> instance.group(
				Codec.BOOL.optionalFieldOf("rain_growth").forGetter(Stored::rain),
				Codec.INT.optionalFieldOf("rain_growth_ticks").forGetter(Stored::rainTicks),
				Codec.BOOL.optionalFieldOf("unattended_kill_xp").forGetter(Stored::unattended),
				Codec.INT.optionalFieldOf("unattended_kill_percent").forGetter(Stored::unattendedPercent),
				Codec.INT.optionalFieldOf("request_seconds").forGetter(Stored::requestSeconds),
				Codec.BOOL.optionalFieldOf("wear_anything").forGetter(Stored::wearAnything),
				Codec.BOOL.optionalFieldOf("hat_list_allows").forGetter(Stored::hatListAllows),
				Codec.STRING.listOf().optionalFieldOf("hat_list").forGetter(Stored::hatList),
				Codec.BOOL.optionalFieldOf("hat_shift_click").forGetter(Stored::hatShiftClick),
				Codec.BOOL.optionalFieldOf("hat_mobs").forGetter(Stored::hatMobs),
				Codec.BOOL.optionalFieldOf("too_expensive").forGetter(Stored::tooExpensive)
			).apply(instance, Stored::new));
		}

		static final Codec<Choices> CODEC = Stored.CODEC.xmap(Choices::fromStored, Choices::toStored);
		private static final SavedDataType<Choices> TYPE = new SavedDataType<>(
			Identifier.fromNamespaceAndPath("pandorical", "world_rules"), Choices::new, CODEC, DataFixTypes.LEVEL);

		Boolean rain;
		Integer rainTicks;
		Boolean unattended;
		Integer unattendedPercent;
		Integer requestSeconds;
		Boolean wearAnything;
		Boolean hatListAllows;
		List<String> hatList;
		Boolean hatShiftClick;
		Boolean hatMobs;
		Boolean tooExpensive;

		/** The running server's, held weakly: asked on every random tick that lands in the rain. */
		private record Held(java.lang.ref.WeakReference<MinecraftServer> server, Choices choices) {}

		private static volatile Held held;

		static Choices get(MinecraftServer server) {
			Held now = held;
			if (now != null && now.server().get() == server) return now.choices();
			Choices choices = server.overworld().getDataStorage().computeIfAbsent(TYPE);
			held = new Held(new java.lang.ref.WeakReference<>(server), choices);
			return choices;
		}

		private static Choices fromStored(Stored stored) {
			Choices choices = new Choices();
			choices.rain = stored.rain().orElse(null);
			choices.rainTicks = stored.rainTicks().orElse(null);
			choices.unattended = stored.unattended().orElse(null);
			choices.unattendedPercent = stored.unattendedPercent().orElse(null);
			choices.requestSeconds = stored.requestSeconds().orElse(null);
			choices.wearAnything = stored.wearAnything().orElse(null);
			choices.hatListAllows = stored.hatListAllows().orElse(null);
			choices.hatList = stored.hatList().map(List::copyOf).orElse(null);
			choices.hatShiftClick = stored.hatShiftClick().orElse(null);
			choices.hatMobs = stored.hatMobs().orElse(null);
			choices.tooExpensive = stored.tooExpensive().orElse(null);
			return choices;
		}

		private Stored toStored() {
			return new Stored(Optional.ofNullable(rain), Optional.ofNullable(rainTicks), Optional.ofNullable(unattended),
				Optional.ofNullable(unattendedPercent), Optional.ofNullable(requestSeconds), Optional.ofNullable(wearAnything),
				Optional.ofNullable(hatListAllows), Optional.ofNullable(hatList), Optional.ofNullable(hatShiftClick),
				Optional.ofNullable(hatMobs), Optional.ofNullable(tooExpensive));
		}
	}
}
