package justfatlard.pandorical.gametest;

import java.util.ArrayList;
import java.util.List;

import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.SwingStyle;
import justfatlard.pandorical.client.animation.ClientSwingStyles;
import justfatlard.pandorical.client.animation.SwingDrawBack;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SwingAnimationType;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.phys.Vec3;

/**
 * A server declares heavy swings for any stack with Bane of Arthropods ({@code GateContent}), and a
 * Pandorical client draws them so, for the player and for a player model beside them: the game's
 * swing held at rest and the arm drawn back early on, snapped through by half way, and a stack
 * without the enchantment swung as the game swings it.
 */
public final class SwingStylesDrawn implements FabricClientGameTest {

	/** A swing the length Powerstrike gives its tools. */
	private static final int TICKS = 10;
	private static final float[] PARTIALS = {0F, 0.25F, 0.5F, 0.75F};

	private record Sample(float raw, float drawn, float drawBack) {}

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.waitFor(s -> PandoricalApi.isContentReady(connection.getServerPlayer()));
			server.runCommand("gamemode creative @a");

			BlockPos base = server.computeOnServer(s -> Pictures.ground(s.overworld(),
				connection.getServerPlayer().getBlockX(), connection.getServerPlayer().getBlockZ()));
			int mannequin = server.computeOnServer(s -> {
				ServerLevel level = s.overworld();
				connection.getServerPlayer().setItemSlot(EquipmentSlot.MAINHAND, heavy(level));
				Mannequin model = EntityTypes.MANNEQUIN.create(level, EntitySpawnReason.COMMAND);
				model.snapTo(base.getX() + 0.5, base.getY(), base.getZ() + 3.5, 180F, 0F);
				model.setYHeadRot(180F);
				model.setYBodyRot(180F);
				model.setItemSlot(EquipmentSlot.MAINHAND, heavy(level));
				level.addFreshEntity(model);
				return model.getId();
			});
			Pictures.look(server, Vec3.atBottomCenterOf(base), Vec3.atBottomCenterOf(base).add(0, 1.2, 3.5));
			context.waitFor(client -> client.level.getEntity(mannequin) instanceof Mannequin model
				&& ClientSwingStyles.styleFor(model.getMainHandItem()) != null
				&& ClientSwingStyles.styleFor(client.player.getMainHandItem()) != null);

			List<String> wrong = new ArrayList<>();
			checkHeavy("the player", swing(context, client -> client.player), wrong);
			checkHeavy("the player model", swing(context, client -> (LivingEntity) client.level.getEntity(mannequin)), wrong);
			checkModelDrawnBack(context, mannequin, wrong);

			// The same stack without the enchantment swings as the game swings it.
			server.runOnServer(s -> connection.getServerPlayer().setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_AXE)));
			context.waitFor(client -> client.player.getMainHandItem().is(Items.DIAMOND_AXE)
				&& client.player.getMainHandItem().getEnchantments().isEmpty());
			List<Sample> plain = swing(context, client -> client.player);
			if (plain.stream().noneMatch(sample -> sample.raw > 0.3F)) wrong.add("the plain axe never swung");
			for (Sample sample : plain) {
				if (sample.drawn != sample.raw || sample.drawBack != 0F) {
					wrong.add("a plain axe swung at " + sample.raw + " is drawn at " + sample.drawn + ", drawn back " + sample.drawBack);
					break;
				}
			}

			// A tag rule, with its own style.
			server.runOnServer(s -> connection.getServerPlayer().setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.NETHERITE_HOE)));
			context.waitFor(client -> client.player.getMainHandItem().is(Items.NETHERITE_HOE));
			SwingStyle tagged = context.computeOnClient(client -> ClientSwingStyles.styleFor(client.player.getMainHandItem()));
			if (tagged == null || tagged.windUp() != 0.2F || tagged.cockBack() != 60F) wrong.add("a hoe in the tag swings as " + tagged);

			if (Pictures.wanted()) pictures(context, server, connection, base, mannequin);
			check(wrong.isEmpty(), String.join("; ", wrong));
		}
		System.out.println("[pandorical test] PASSED SwingStylesDrawn");
	}

	private static ItemStack heavy(ServerLevel level) {
		ItemStack axe = new ItemStack(Items.DIAMOND_AXE);
		axe.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.BANE_OF_ARTHROPODS), 1);
		return axe;
	}

	/** One swing of {@link #TICKS}, read off the render state at quarter ticks from start to end. */
	private static List<Sample> swing(ClientGameTestContext context, java.util.function.Function<Minecraft, LivingEntity> who) {
		context.runOnClient(client -> who.apply(client).swing(InteractionHand.MAIN_HAND,
			new SwingAnimation(SwingAnimationType.WHACK, TICKS), false));
		List<Sample> samples = new ArrayList<>();
		for (int tick = 0; tick <= TICKS + 2; tick++) {
			samples.addAll(context.computeOnClient(client -> {
				LivingEntity entity = who.apply(client);
				List<Sample> now = new ArrayList<>();
				for (float partial : PARTIALS) {
					float raw = entity.getSwingAnimation(partial);
					var state = (ArmedEntityRenderState) client.getEntityRenderDispatcher().extractEntity(entity, partial);
					now.add(new Sample(raw, state.swingAnimation, ((SwingDrawBack) state).pandorical$getDrawBack()));
				}
				return now;
			}));
			context.waitTick();
		}
		return samples;
	}

	private static void checkHeavy(String who, List<Sample> samples, List<String> wrong) {
		SwingStyle heavy = SwingStyle.HEAVY;
		for (Sample sample : samples) {
			if (Math.abs(sample.drawn - heavy.progress(sample.raw)) > 1e-4F
					|| Math.abs(sample.drawBack - heavy.cockDegrees(sample.raw)) > 1e-3F) {
				wrong.add(who + " swung at " + sample.raw + " is drawn at " + sample.drawn + ", drawn back " + sample.drawBack
					+ "; heavy is " + heavy.progress(sample.raw) + ", " + heavy.cockDegrees(sample.raw));
				return;
			}
		}
		// Early on the game's swing is held and the arm drawn back.
		if (samples.stream().noneMatch(sample -> sample.raw > 0.05F && sample.raw < heavy.windUp()
				&& sample.drawn == 0F && sample.drawBack > heavy.cockBack() * 0.3F)) {
			wrong.add(who + " was never held drawn back early in the swing: " + samples);
		}
		// By half way it has snapped through the strike.
		if (samples.stream().noneMatch(sample -> sample.raw >= 0.45F && sample.raw <= 0.6F && sample.drawn >= 0.25F)) {
			wrong.add(who + " had not snapped through by half way: " + samples);
		}
	}

	/**
	 * The third-person arm is lifted by the draw-back: the model posed from the same state with
	 * and without it, its swinging arm the draw-back apart.
	 */
	@SuppressWarnings({"unchecked", "rawtypes"})
	private static void checkModelDrawnBack(ClientGameTestContext context, int mannequin, List<String> wrong) {
		context.runOnClient(client -> ((LivingEntity) client.level.getEntity(mannequin)).swing(InteractionHand.MAIN_HAND,
			new SwingAnimation(SwingAnimationType.WHACK, 100), false));
		context.waitTicks(15);
		String said = context.computeOnClient(client -> {
			var state = (HumanoidRenderState) client.getEntityRenderDispatcher().extractEntity(client.level.getEntity(mannequin), 0F);
			float drawBack = ((SwingDrawBack) state).pandorical$getDrawBack();
			if (drawBack < 30F) return "the player model is drawn back only " + drawBack + " degrees, 15 ticks into a 100-tick heavy swing";
			var renderer = (LivingEntityRenderer) client.getEntityRenderDispatcher().getRenderer(state);
			HumanoidModel model = (HumanoidModel) renderer.getModel();
			model.setupAnim(state);
			float lifted = model.rightArm.xRot;
			((SwingDrawBack) state).pandorical$setDrawBack(0F);
			model.setupAnim(state);
			float resting = model.rightArm.xRot;
			float expected = (float) Math.toRadians(drawBack);
			return Math.abs((resting - lifted) - expected) < 1e-3F ? ""
				: "the player model's arm is lifted " + Math.toDegrees(resting - lifted) + " degrees by a draw-back of " + drawBack;
		});
		if (!said.isEmpty()) wrong.add(said);
	}

	/**
	 * First person, the axe held up and back at the top of the wind-up with the player model ahead
	 * doing the same; then the player model from the side. Swings of 400 ticks, so the wind-up
	 * holds still for the shutter.
	 */
	private static void pictures(ClientGameTestContext context, TestServerContext server, TestServerConnection connection,
			BlockPos base, int mannequin) {
		server.runOnServer(s -> connection.getServerPlayer().setItemSlot(EquipmentSlot.MAINHAND, heavy(s.overworld())));
		server.runCommand("time set 2000");
		server.runCommand("weather clear");
		Pictures.look(server, Vec3.atBottomCenterOf(base), Vec3.atBottomCenterOf(base).add(0, 1.0, 3.5));
		Pictures.settle(context, connection);
		context.runOnClient(client -> client.gui.hud.getChat().clearMessages(false));
		windUp(context, client -> client.player);
		windUp(context, client -> (LivingEntity) client.level.getEntity(mannequin));
		context.waitTicks(100);
		shoot(context, "swing-styles-first-person");

		Pictures.stage(context, server, Pictures.MORNING);
		Pictures.look(server, Vec3.atBottomCenterOf(base).add(3.2, 0, 3.0), Vec3.atBottomCenterOf(base).add(0, 1.2, 3.5));
		Pictures.settle(context, connection);
		windUp(context, client -> (LivingEntity) client.level.getEntity(mannequin));
		context.waitTicks(100);
		shoot(context, "swing-styles-third-person");
	}

	private static void windUp(ClientGameTestContext context, java.util.function.Function<Minecraft, LivingEntity> who) {
		context.runOnClient(client -> who.apply(client).swing(InteractionHand.MAIN_HAND,
			new SwingAnimation(SwingAnimationType.WHACK, 400), false));
	}

	private static void shoot(ClientGameTestContext context, String name) {
		var shot = context.takeScreenshot(TestScreenshotOptions.of(name).withSize(2048, 1152).disableCounterPrefix());
		System.out.println("[pandorical test] picture " + shot.toAbsolutePath());
	}

	private static void check(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}
}
