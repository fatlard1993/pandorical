package justfatlard.pandorical.sleep;

import justfatlard.pandorical.api.SettingsApi;
import net.minecraft.server.level.ServerPlayer;

/** The sped-up night's finer choices, on Pandorical's server settings, in a folded section of their own. */
public final class SleepSettings {
	private SleepSettings() {}

	public static void declare(SettingsApi.Group settings) {
		settings.section("Sleeping, in more detail", "How a night sped up by sleeping counts its sleepers and what else keeps pace", true);
		toggle(settings, SleepWorld.WAIT_FOR_PERCENTAGE, "Wait for the sleeping percentage",
			"Speed up only once as many are asleep as the playersSleepingPercentage gamerule asks; otherwise one sleeper is enough");
		settings.decimal("sleepPull", "How much a few sleepers count", 0.05, 1, 0.05, 0.5)
			.describe("0.5 speeds the night in proportion to the share asleep; higher, a few sleepers speed it nearly as much as all")
			.enabledWhen(SleepSettings::speeding)
			.backedBy(player -> SleepWorld.amount(player.level().getServer(), SleepWorld.PULL) / 100.0,
				(player, pull) -> SleepWorld.choose(player.level().getServer(), SleepWorld.PULL, (int) Math.round(pull * 100)));
		toggle(settings, SleepWorld.MESSAGES, "Countdown in the action bar", "How many are asleep, and how long till dawn or how many more are needed");
		settings.note("While the night runs fast, these run fast with it, near players as vanilla ticks them.");
		toggle(settings, SleepWorld.RANDOM_TICKS, "Crops and plants grow", "Random ticks: crops, saplings, sugar cane, leaves decaying");
		toggle(settings, SleepWorld.BLOCK_ENTITIES, "Furnaces, hoppers and the like work", "Every block entity: furnaces smelt, hoppers move, brewing stands brew");
		toggle(settings, SleepWorld.SNOW, "Snow settles", "In the snow, while it snows");
		toggle(settings, SleepWorld.ICE, "Water freezes", "In cold places");
		toggle(settings, SleepWorld.LIGHTNING, "Lightning strikes", "In a thunderstorm that started after bedtime");
		toggle(settings, SleepWorld.GAME_TIME, "Game time and scheduled functions", "The world's tick count, and data pack functions scheduled on it");
		toggle(settings, SleepWorld.ANIMALS, "Animals live through it", "They wander, grow up and breed as through the hours");
		pace(settings, "sleepAnimalPace", "Animals' pace, percent of the night's", SleepWorld.ANIMAL_PACE, SleepWorld.ANIMALS);
		toggle(settings, SleepWorld.MONSTERS, "Monsters live through it", "They wander, burn at dawn and despawn as through the hours");
		pace(settings, "sleepMonsterPace", "Monsters' pace, percent of the night's", SleepWorld.MONSTER_PACE, SleepWorld.MONSTERS);
	}

	private static boolean speeding(ServerPlayer player) {
		return SleepSpeed.enabled(player.level().getServer());
	}

	private static void toggle(SettingsApi.Group settings, SleepWorld.Choice<Boolean> choice, String label, String description) {
		settings.toggle("sleep." + choice.key(), label, choice.fallback())
			.describe(description)
			.enabledWhen(SleepSettings::speeding)
			.backedBy(player -> SleepWorld.on(player.level().getServer(), choice),
				(player, on) -> SleepWorld.choose(player.level().getServer(), choice, on));
	}

	private static void pace(SettingsApi.Group settings, String key, String label, SleepWorld.Choice<Integer> choice, SleepWorld.Choice<Boolean> on) {
		settings.number(key, label, 0, 200, 5, choice.fallback())
			.describe("100 keeps them up with the racing night; 0 leaves them at their usual pace while it races by")
			.enabledWhen(player -> speeding(player) && SleepWorld.on(player.level().getServer(), on))
			.backedBy(player -> SleepWorld.amount(player.level().getServer(), choice),
				(player, pace) -> SleepWorld.choose(player.level().getServer(), choice, pace));
	}
}
