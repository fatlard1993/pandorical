package justfatlard.pandorical.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import justfatlard.pandorical.client.body.BodyShape;
import justfatlard.pandorical.client.body.Ragdolls;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Vector3f;

/**
 * Every living kind, grown and young, is measured from its own model for the way it falls limp, and
 * comes out about the size it is. One that is not falls as a plain box and sinks into the ground.
 */
public final class CreaturesMeasured implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		List<String> wrong = new ArrayList<>();
		int[] measured = {0};
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			world.getConnection().waitForChunksRender();
			context.runOnClient(client -> {
				for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
					// The dragon is drawn by a renderer of its own, and never falls limp.
					if (type == EntityTypes.PLAYER || type == EntityTypes.ENDER_DRAGON) continue;
					if (!(type.create(client.level, EntitySpawnReason.COMMAND) instanceof LivingEntity one)) continue;
					// Never in the world, and the game draws nothing that has no id.
					one.setId(-1000 - measured[0]);
					one.setPos(client.player.position());
					measure(one, "", measured, wrong);
					if (one instanceof net.minecraft.world.entity.AgeableMob young) {
						young.setBaby(true);
						if (young.isBaby()) measure(young, " (young)", measured, wrong);
					}
				}
				measure(client.player, "", measured, wrong);
			});
		}
		context.waitTicks(10);
		if (measured[0] < 60) wrong.add("only " + measured[0] + " kinds were measured");
		if (!wrong.isEmpty()) throw new AssertionError(String.join("; ", wrong));
		System.out.println("[pandorical test] PASSED CreaturesMeasured: " + measured[0]);
	}

	private static void measure(LivingEntity one, String age, int[] measured, List<String> wrong) {
		String name = BuiltInRegistries.ENTITY_TYPE.getKey(one.getType()).getPath() + age;
		BodyShape shape = Ragdolls.measured(one);
		if (shape == null) {
			wrong.add(name + " cannot be measured");
			return;
		}
		measured[0]++;
		Vector3f size = shape.max().sub(shape.min(), new Vector3f());
		System.out.println(String.format(Locale.ROOT, "[pandorical test] %s: hitbox %.2f by %.2f, measured %.2f by %.2f by %.2f from %.2f, %d limbs",
			name, one.getBbWidth(), one.getBbHeight(), size.x, size.y, size.z, shape.min().y, shape.joints().size()));
		float most = 3 * Math.max(one.getBbHeight(), one.getBbWidth()) + 1;
		if (!(size.x > 0 && size.y > 0 && size.z >= 0 && size.x < most && size.y < most && size.z < most)) wrong.add(name + " measures " + size);
	}
}
