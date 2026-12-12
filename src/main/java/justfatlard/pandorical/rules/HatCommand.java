package justfatlard.pandorical.rules;

import com.mojang.brigadier.CommandDispatcher;
import justfatlard.pandorical.api.PandoricalApi;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;
import net.minecraft.world.item.enchantment.EnchantmentHelper;

/**
 * {@code /hat}: what is in your hand goes on your head, and what was on your head comes to your
 * hand, while the world lets anything be worn there. A cursed helmet stays put outside creative,
 * as it would in the inventory.
 */
public final class HatCommand {
	private HatCommand() {}

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("hat").executes(context -> {
			ServerPlayer player = context.getSource().getPlayerOrException();
			String why = swap(player);
			if (why != null) {
				context.getSource().sendFailure(Component.literal(why));
				return 0;
			}
			return 1;
		}));
		PandoricalApi.commandHelp().describe("/hat",
			"What is in your hand goes on your head, and your hat comes to your hand; while anything can be worn on the head.");
	}

	/** Why the swap was refused, or null once it is done. */
	public static String swap(ServerPlayer player) {
		if (!WorldRules.wearAnything(player.level().getServer())) return "This world only lets helmets be worn on the head";
		ItemStack held = player.getMainHandItem();
		ItemStack worn = player.getItemBySlot(EquipmentSlot.HEAD);
		if (held.isEmpty() && worn.isEmpty()) return "Nothing in your hand to wear";
		if (!held.isEmpty() && !player.isEquippableInSlot(held, EquipmentSlot.HEAD)
				&& !WorldRules.wearable(player.level().getServer(), held)) {
			return "This world does not let that be worn";
		}
		if (!player.isCreative() && EnchantmentHelper.has(worn, EnchantmentEffectComponents.PREVENT_ARMOR_CHANGE)) {
			return "What you are wearing is cursed to stay on";
		}
		player.setItemSlot(EquipmentSlot.HEAD, held.copy());
		player.setItemSlot(EquipmentSlot.MAINHAND, worn.copy());
		return null;
	}
}
