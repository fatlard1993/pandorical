package justfatlard.pandorical.gametest;

import justfatlard.pandorical.client.render.EffectTimers;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;

/**
 * An effect with an end gets a bar that starts below full once it has ticked and shrinks as it runs
 * down, measured against the duration it was given; an infinite effect gets none. The HUD text
 * reads the time left in each style, and the "by time left" colour runs green to red.
 */
public final class EffectTimersShow implements FabricClientGameTest {

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, "pandorical", session -> {
			if (!context.computeOnClient(client -> EffectTimers.active())) throw new AssertionError("effect timers are not on by default");
			session.onServer(server -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "effect give @a speed 20"));
			session.waitTicks(40);
			float first = context.computeOnClient(client -> leftOf(client.player.getEffect(MobEffects.SPEED)));
			if (!(first > 0.0F && first < 1.0F)) {
				throw new AssertionError("two seconds into a twenty second effect its bar reads " + first + ", not between empty and full");
			}
			session.waitTicks(40);
			float later = context.computeOnClient(client -> leftOf(client.player.getEffect(MobEffects.SPEED)));
			if (!(later < first)) throw new AssertionError("the bar went from " + first + " to " + later + " instead of shrinking");

			// Four seconds into a twenty second effect, the compact text is its whole seconds left.
			String live = context.computeOnClient(client -> EffectTimers.timeText(client.player.getEffect(MobEffects.SPEED)));
			if (live == null || !live.matches("1[4-6]")) throw new AssertionError("four seconds into a twenty second effect its text reads " + live);

			// More left than the player wants shown: no bar until it runs below.
			context.runOnClient(client -> offer("effect_timers_hide_above", "10"));
			float hidden = context.computeOnClient(client -> leftOf(client.player.getEffect(MobEffects.SPEED)));
			context.runOnClient(client -> offer("effect_timers_hide_above", "0"));
			if (hidden != -1.0F) throw new AssertionError("with sixteen seconds left and bars hidden above ten, the bar reads " + hidden);

			session.onServer(server -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "effect give @a night_vision infinite"));
			session.waitTicks(5);
			float infinite = context.computeOnClient(client -> leftOf(client.player.getEffect(MobEffects.NIGHT_VISION)));
			if (infinite != -1.0F) throw new AssertionError("an infinite effect reads " + infinite + " rather than having no bar");
			session.onServer(server -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "effect clear @a"));

			expect(EffectTimers.timeText(400, "compact"), "20");
			expect(EffectTimers.timeText(399, "compact"), "19");
			expect(EffectTimers.timeText(90 * 20, "compact"), "1m");
			expect(EffectTimers.timeText(2 * 72000 + 1200, "compact"), "2h");
			expect(EffectTimers.timeText(45 * 20, "clock"), "0:45");
			expect(EffectTimers.timeText(90 * 20, "clock"), "1:30");
			expect(EffectTimers.timeText(3723 * 20, "clock"), "1:02:03");
			expect(EffectTimers.timeText(90 * 20, "seconds"), "90s");

			int full = EffectTimers.timeColor(0.95F);
			int empty = EffectTimers.timeColor(0.05F);
			if (!(net.minecraft.util.ARGB.green(full) > 200 && net.minecraft.util.ARGB.red(full) < 100)) {
				throw new AssertionError(String.format("by time left, nearly full is %08X, not green", full));
			}
			if (!(net.minecraft.util.ARGB.red(empty) > 200 && net.minecraft.util.ARGB.green(empty) < 100)) {
				throw new AssertionError(String.format("by time left, nearly empty is %08X, not red", empty));
			}

			System.out.println("[pandorical-test] effect timers passed");
		});
	}

	private static void expect(String got, String wanted) {
		if (!wanted.equals(got)) throw new AssertionError("expected \"" + wanted + "\", got \"" + got + "\"");
	}

	private static void offer(String key, String value) {
		var setting = justfatlard.pandorical.client.settings.ClientSettings.INSTANCE.groupOf("pandorical").items().stream()
			.filter(item -> item.key.equals(key)).findFirst()
			.orElseThrow(() -> new AssertionError("Pandorical's client settings have no " + key));
		String refused = setting.offer(value);
		if (refused != null) throw new AssertionError(key + " refused " + value + ": " + refused);
	}

	private static float leftOf(MobEffectInstance effect) {
		if (effect == null) return Float.NaN;
		return EffectTimers.fraction(effect);
	}
}
