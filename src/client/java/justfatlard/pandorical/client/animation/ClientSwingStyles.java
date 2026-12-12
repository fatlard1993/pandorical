package justfatlard.pandorical.client.animation;

import justfatlard.pandorical.api.NotUnderstood;
import justfatlard.pandorical.api.SwingStyle;
import justfatlard.pandorical.client.ClientNotices;
import justfatlard.pandorical.protocol.SwingStylesS2C;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwingAnimationType;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The server's swing styles, and the arithmetic that draws a swing in one: where the game's swing
 * is drawn, and how far the arm is drawn back, read off as each swinging entity is drawn.
 */
public final class ClientSwingStyles {
	private ClientSwingStyles() {}

	private sealed interface Rule permits EnchantmentRule, TagRule {
		SwingStyle style();

		/** {@link SwingStyle#held}, worked out once. */
		SwingStyle held();

		boolean covers(ItemStack stack);
	}

	private record EnchantmentRule(Identifier id, SwingStyle style, SwingStyle held) implements Rule {
		@Override
		public boolean covers(ItemStack stack) {
			for (Holder<Enchantment> enchantment : stack.getEnchantments().keySet()) {
				if (enchantment.is(id)) return true;
			}
			return false;
		}
	}

	private record TagRule(TagKey<net.minecraft.world.item.Item> tag, SwingStyle style, SwingStyle held) implements Rule {
		@Override
		public boolean covers(ItemStack stack) {
			return stack.is(tag);
		}
	}

	/** Swapped whole, read from the render thread. */
	private static volatile List<Rule> rules = List.of();

	public static void handle(SwingStylesS2C payload) {
		List<Rule> next = new ArrayList<>();
		for (SwingStylesS2C.Rule rule : payload.rules()) {
			SwingStyle style = SwingStyle.clamped(rule.windUp(), rule.snap(), rule.landing(), rule.cockBack());
			switch (rule.kind()) {
				case SwingStylesS2C.ENCHANTMENT -> next.add(new EnchantmentRule(rule.id(), style, style.held()));
				case SwingStylesS2C.ITEM_TAG -> next.add(new TagRule(TagKey.create(Registries.ITEM, rule.id()), style, style.held()));
				default -> ClientNotices.report(NotUnderstood.SWING_RULE, Integer.toString(rule.kind()));
			}
		}
		rules = List.copyOf(next);
	}

	public static void clear() {
		rules = List.of();
	}

	/** The style a stack swings in, or null for the game's own swing. */
	public static @Nullable SwingStyle styleFor(ItemStack stack) {
		Rule rule = ruleFor(stack);
		return rule == null ? null : rule.style();
	}

	private static @Nullable Rule ruleFor(ItemStack stack) {
		List<Rule> now = rules;
		if (now.isEmpty() || stack.isEmpty()) return null;
		for (Rule rule : now) {
			if (rule.covers(stack)) return rule;
		}
		return null;
	}

	/**
	 * The style an entity's swing is drawn in right now: a whack, with a stack some rule covers; and
	 * {@link SwingStyle#held} of it when this swing began while the last was still under way.
	 */
	public static @Nullable SwingStyle styleOf(LivingEntity entity) {
		if (rules.isEmpty()) return null;
		LivingEntity.SwingDescription swing = entity.getCurrentSwing();
		if (swing == null || swing.animation().type() != SwingAnimationType.WHACK) return null;
		Rule rule = ruleFor(entity.getItemInHand(swing.hand()));
		if (rule == null) return null;
		return continues(entity) ? rule.held() : rule.style();
	}

	/** Whether the entity's swing began while the last one was still under way. */
	public static boolean continues(LivingEntity entity) {
		var state = ((justfatlard.pandorical.client.mixin.LivingEntitySwingAccessor) entity).pandorical$swingState();
		return ((SwingContinuation) state).pandorical$continues();
	}
}
