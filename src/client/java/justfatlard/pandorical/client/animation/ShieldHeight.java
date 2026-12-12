package justfatlard.pandorical.client.animation;

import justfatlard.pandorical.client.settings.ClientPrefs;
import justfatlard.pandorical.client.settings.ClientSettings;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * How far below the game's own place a shield is held in first person, in each hand, so it hides
 * less of the view. Left to a mod of its own for the job when one is installed, so the shield is
 * not lowered twice.
 */
public final class ShieldHeight {
	private ShieldHeight() {}

	private static final Map<InteractionHand, String> KEYS = Map.of(
		InteractionHand.MAIN_HAND, "shield_lowered_main_hand",
		InteractionHand.OFF_HAND, "shield_lowered_off_hand");
	/** Lowered all the way: in view units, enough to leave the rim showing at the foot of the screen. */
	private static final float FULL_DROP = 0.3F;
	private static final List<String> OWNERS = List.of("shieldscaler", "custom_shield_scale", "overlaytweaks");

	private static final Map<InteractionHand, Integer> lowered = new EnumMap<>(InteractionHand.class);
	private static final boolean LEFT_TO_ANOTHER =
		OWNERS.stream().anyMatch(FabricLoader.getInstance()::isModLoaded);

	public static void register() {
		ClientSettings.INSTANCE.group("pandorical", "Pandorical")
			.number(KEYS.get(InteractionHand.OFF_HAND), "Shield lowered, off hand",
				"How far below its usual place a shield in your off hand is held in first person, in percent, so it hides less of the view; 0 is vanilla's",
				0, 100, 5, () -> lowered(InteractionHand.OFF_HAND), percent -> setLowered(InteractionHand.OFF_HAND, percent))
			.defaultsTo(0)
			.enabledWhen(() -> !LEFT_TO_ANOTHER)
			.number(KEYS.get(InteractionHand.MAIN_HAND), "Shield lowered, main hand",
				"The same for a shield in your main hand",
				0, 100, 5, () -> lowered(InteractionHand.MAIN_HAND), percent -> setLowered(InteractionHand.MAIN_HAND, percent))
			.defaultsTo(0)
			.enabledWhen(() -> !LEFT_TO_ANOTHER);
	}

	public static int lowered(InteractionHand hand) {
		return lowered.computeIfAbsent(hand, held -> {
			try {
				return Math.clamp(Integer.parseInt(ClientPrefs.get(KEYS.get(held), "0").strip()), 0, 100);
			} catch (NumberFormatException e) {
				return 0;
			}
		});
	}

	private static void setLowered(InteractionHand hand, int percent) {
		lowered.put(hand, percent);
		ClientPrefs.set(KEYS.get(hand), Integer.toString(percent));
	}

	/** How far down to draw {@code stack} held in {@code hand} in first person, in view units; 0 for anything but a shield. */
	public static float drop(ItemStack stack, InteractionHand hand) {
		if (LEFT_TO_ANOTHER || !stack.has(DataComponents.BLOCKS_ATTACKS)) return 0F;
		return lowered(hand) / 100F * FULL_DROP;
	}
}
