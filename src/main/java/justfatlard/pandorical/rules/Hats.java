package justfatlard.pandorical.rules;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.dispenser.BlockSource;
import net.minecraft.core.dispenser.DispenseBehavior;
import net.minecraft.core.dispenser.DispenseBehaviorIds;
import net.minecraft.core.dispenser.DropItemDispenseBehavior;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Where something that is not a helmet gets onto a head, besides the helmet slot and /hat. */
public final class Hats {
	private Hats() {}

	/** How high on an armour stand, in its own unscaled blocks, a click counts as on its head; vanilla's own line. */
	private static final double ARMOR_STAND_HEAD = 1.6;

	/**
	 * A dispenser's behaviours for a stack, with putting it on the head of whoever stands in front
	 * tried just before it is dropped, when the world lets it be worn and the stack has the default
	 * behaviours: an arrow is still shot and a bucket still poured.
	 */
	public static List<DispenseBehavior> withHat(List<DispenseBehavior> behaviors, ItemStack stack, ServerLevel level) {
		if (!behaviors.equals(defaults(level)) || !WorldRules.wearable(level.getServer(), stack)) return behaviors;
		int drop = behaviors.indexOf(DropItemDispenseBehavior.INSTANCE);
		if (drop < 0) return behaviors;
		List<DispenseBehavior> withHat = new ArrayList<>(behaviors);
		withHat.add(drop, PutOnHead.INSTANCE);
		return withHat;
	}

	private static List<DispenseBehavior> defaults(ServerLevel level) {
		return level.registryAccess().lookupOrThrow(Registries.DISPENSE_BEHAVIOR).get(DispenseBehaviorIds.DEFAULT)
			.map(Holder::value).orElse(List.of());
	}

	/** Whether a click at {@code location} on this armour stand is on its head. */
	public static boolean onHead(ArmorStand stand, Vec3 location) {
		return location.y / (stand.getScale() * stand.getAgeScale()) >= ARMOR_STAND_HEAD;
	}

	private static ItemStack helmet;

	/** Whether an anvil would put this enchantment on a helmet, and so on anything worn instead. */
	public static boolean helmetTakes(Enchantment enchantment) {
		if (helmet == null) helmet = new ItemStack(Items.IRON_HELMET);
		return enchantment.canEnchant(helmet);
	}

	private static final class PutOnHead implements DispenseBehavior {
		static final PutOnHead INSTANCE = new PutOnHead();
		private static final MapCodec<PutOnHead> CODEC = MapCodec.unit(INSTANCE);

		@Override
		public DispenseResult execute(BlockSource source, ItemStack dispensed) {
			BlockPos pos = source.pos().relative(source.state().getValue(DispenserBlock.FACING));
			List<LivingEntity> bareHeaded = source.level().getEntitiesOfClass(LivingEntity.class, new AABB(pos),
				entity -> entity.isAlive() && !entity.isSpectator() && entity.canUseSlot(EquipmentSlot.HEAD)
					&& entity.getItemBySlot(EquipmentSlot.HEAD).isEmpty());
			if (bareHeaded.isEmpty()) return DispenseResult.failure();
			LivingEntity wearer = bareHeaded.getFirst();
			wearer.setItemSlot(EquipmentSlot.HEAD, dispensed.split(1));
			if (wearer instanceof Mob mob) {
				mob.setGuaranteedDrop(EquipmentSlot.HEAD);
				mob.setPersistenceRequired();
			}
			return DispenseResult.success(dispensed);
		}

		@Override
		public MapCodec<PutOnHead> codec() {
			return CODEC;
		}
	}
}
