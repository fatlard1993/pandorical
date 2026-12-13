package justfatlard.pandorical.client.animation;

import justfatlard.pandorical.client.api.ClientSettingsApi;
import justfatlard.pandorical.client.settings.Pref;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * Where a shield is held in first person: lower than the game's own place in each hand, so it
 * hides less of the view, or out of sight until it is raised. Left to a mod of its own for the
 * job when one is installed, so the shield is not moved twice.
 */
public final class ShieldHeight {
	private ShieldHeight() {}

	private static final Pref<Integer> OFF_HAND = Pref.integer("shield_lowered_off_hand", 0);
	private static final Pref<Integer> MAIN_HAND = Pref.integer("shield_lowered_main_hand", 0);
	private static final Pref<Boolean> HIDE_UNUSED = Pref.bool("shield_hidden_until_raised", false);
	/** Lowered all the way: in view units, enough to leave the rim showing at the foot of the screen. */
	private static final float FULL_DROP = 0.3F;
	private static final List<String> OWNERS = List.of("shieldscaler", "custom_shield_scale");
	private static final boolean LEFT_TO_ANOTHER =
		OWNERS.stream().anyMatch(FabricLoader.getInstance()::isModLoaded);

	/** On Pandorical's page, in a section of their own. */
	public static void settings(ClientSettingsApi.Group group) {
		group.section("Shield", "Where a shield is held in first person, so it hides less of the view", true)
			.number(OFF_HAND.key, "Shield lowered, off hand",
				"How far below its usual place a shield in your off hand is held in first person, in percent, so it hides less of the view; 0 is vanilla's",
				0, 100, 5, OFF_HAND::get, OFF_HAND::set)
			.defaultsTo(0)
			.enabledWhen(() -> !LEFT_TO_ANOTHER)
			.number(MAIN_HAND.key, "Shield lowered, main hand",
				"The same for a shield in your main hand",
				0, 100, 5, MAIN_HAND::get, MAIN_HAND::set)
			.defaultsTo(0)
			.enabledWhen(() -> !LEFT_TO_ANOTHER)
			.toggle(HIDE_UNUSED.key, "Shield hidden until raised",
				"A shield in first person is out of sight until you block with it",
				HIDE_UNUSED::get, HIDE_UNUSED::set)
			.defaultsTo(false);
	}

	/** How far down to draw {@code stack} held in {@code hand} in first person, in view units; 0 for anything but a shield. */
	public static float drop(ItemStack stack, InteractionHand hand) {
		if (LEFT_TO_ANOTHER || !isShield(stack)) return 0F;
		Pref<Integer> lowered = hand == InteractionHand.MAIN_HAND ? MAIN_HAND : OFF_HAND;
		return Math.clamp(lowered.get(), 0, 100) / 100F * FULL_DROP;
	}

	/** Whether to leave {@code stack} undrawn in first person: a shield, not raised, with the setting on. */
	public static boolean hidden(ItemStack stack, boolean raised) {
		return !raised && HIDE_UNUSED.get() && isShield(stack);
	}

	private static boolean isShield(ItemStack stack) {
		return stack.has(DataComponents.BLOCKS_ATTACKS);
	}
}
