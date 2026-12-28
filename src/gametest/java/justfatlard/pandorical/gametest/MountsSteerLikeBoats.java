package justfatlard.pandorical.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import justfatlard.pandorical.MountPolicy;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Options;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * With free look on, the strafe keys turn a horse, a nautilus and a happy ghast, looking about does
 * not, forward goes the way the mount faces, and looking down still takes the last two down. With
 * it off they go where the rider looks, as the game has it.
 */
public final class MountsSteerLikeBoats implements FabricClientGameTest {

	private record Now(Vec3 at, float heading) {}

	@Override
	public void runTest(ClientGameTestContext context) {
		List<String> wrong = new ArrayList<>();
		Smoke.run(context, "pandorical", session -> {
			try {
				for (EntityType<? extends Mob> type : List.of(EntityTypes.HORSE, EntityTypes.NAUTILUS, EntityTypes.HAPPY_GHAST)) {
					MountPolicy.set(false, true);
					ride(context, session, type, true, wrong);
					MountPolicy.set(false, false);
					ride(context, session, type, false, wrong);
				}
			} finally {
				MountPolicy.clear();
			}
		});
		if (!wrong.isEmpty()) throw new AssertionError(String.join("; ", wrong));
		System.out.println("[pandorical test] PASSED MountsSteerLikeBoats");
	}

	private static void ride(ClientGameTestContext context, Smoke.Session session, EntityType<? extends Mob> type, boolean reined, List<String> wrong) {
		String what = type.getDescription().getString() + (reined ? ", steered by the keys," : ", steered by looking,");
		AtomicReference<UUID> id = new AtomicReference<>();
		AtomicReference<BlockPos> corner = new AtomicReference<>();
		session.onServer(server -> {
			ServerPlayer player = session.player();
			ServerLevel level = player.level();
			BlockPos at = player.blockPosition().above(4);
			corner.set(at);
			Block fill = type == EntityTypes.NAUTILUS ? Blocks.WATER : Blocks.AIR;
			room(level, at, fill, true);
			Mob mount = type.create(level, EntitySpawnReason.COMMAND);
			mount.snapTo(at.getX() + 0.5, at.getY() + (type == EntityTypes.HORSE ? 1 : 5), at.getZ() + 0.5, 0F, 0F);
			mount.setPersistenceRequired();
			if (mount instanceof AbstractHorse horse) horse.setTamed(true);
			if (mount instanceof TamableAnimal tamable) tamable.tame(player);
			if (type == EntityTypes.HAPPY_GHAST) mount.setItemSlot(EquipmentSlot.BODY, new ItemStack(Items.HARNESS.pick(DyeColor.WHITE)));
			else mount.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
			level.addFreshEntity(mount);
			id.set(mount.getUUID());
			if (!player.startRiding(mount)) wrong.add(what + " took no rider");
		});
		session.waitTicks(20);

		look(context, 90F, 0F);
		session.waitTicks(40);
		float looked = now(session, id).heading;
		if (reined && Math.abs(Mth.wrapDegrees(looked)) > 2) wrong.add(what + " turned " + Mth.wrapDegrees(looked) + " as its rider looked aside");
		if (!reined && Math.abs(Mth.wrapDegrees(looked - 90F)) > 10) wrong.add(what + " faces " + looked + ", not the 90 its rider looks");

		if (reined) {
			Now from = now(session, id);
			hold(context, session, options -> options.keyUp, 15);
			Vec3 went = now(session, id).at.subtract(from.at);
			double ahead = went.dot(Vec3.directionFromRotation(0F, from.heading)), aside = went.dot(Vec3.directionFromRotation(0F, from.heading + 90F));
			if (ahead < 0.7 || Math.abs(aside) > ahead / 4) wrong.add(what + " went " + ahead + " ahead and " + aside + " aside on forward");

			Now before = now(session, id);
			hold(context, session, options -> options.keyRight, 10);
			Now after = now(session, id);
			float turned = Mth.wrapDegrees(after.heading - before.heading);
			if (turned < 25 || turned > 150) wrong.add(what + " turned " + turned + " to the right on right");
			hold(context, session, options -> options.keyLeft, 10);
			float back = Mth.wrapDegrees(now(session, id).heading - after.heading);
			if (back > -25 || back < -150) wrong.add(what + " turned " + back + " to the right on left");
		}
		if (type != EntityTypes.HORSE) {
			Now high = now(session, id);
			look(context, 90F, 60F);
			hold(context, session, options -> options.keyUp, 20);
			double down = high.at.y - now(session, id).at.y;
			if (down < 0.5) wrong.add(what + " went down " + down + " with its rider looking down");
		}

		session.onServer(server -> {
			ServerPlayer player = session.player();
			player.stopRiding();
			if (player.level().getEntity(id.get()) instanceof Mob mount) mount.discard();
			room(player.level(), corner.get(), Blocks.AIR, false);
			player.teleportTo(corner.get().getX() + 0.5, corner.get().getY() - 4, corner.get().getZ() + 0.5);
		});
		session.waitTicks(10);
	}

	/** A glass box around the ground they ride on, so water stays in; gone again without it. */
	private static void room(ServerLevel level, BlockPos at, Block fill, boolean walls) {
		int half = 13, high = 12;
		for (BlockPos pos : BlockPos.betweenClosed(at.offset(-half, 0, -half), at.offset(half, high, half))) {
			boolean edge = Math.abs(pos.getX() - at.getX()) == half || Math.abs(pos.getZ() - at.getZ()) == half || pos.getY() == at.getY();
			level.setBlock(pos, (edge ? walls ? Blocks.GLASS : Blocks.AIR : fill).defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		}
	}

	private static Now now(Smoke.Session session, AtomicReference<UUID> id) {
		AtomicReference<Now> now = new AtomicReference<>();
		session.onServer(server -> {
			var mount = session.player().level().getEntity(id.get());
			now.set(new Now(mount.position(), mount.getYRot()));
		});
		return now.get();
	}

	private static void look(ClientGameTestContext context, float yaw, float pitch) {
		context.runOnClient(client -> {
			client.player.setYRot(yaw);
			client.player.setXRot(pitch);
		});
	}

	private static void hold(ClientGameTestContext context, Smoke.Session session, Function<Options, KeyMapping> key, int ticks) {
		context.getInput().holdKey(key);
		session.waitTicks(ticks);
		context.getInput().releaseKey(key);
		session.waitTicks(3);
	}
}
