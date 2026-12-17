package justfatlard.pandorical.gametest;

import java.util.ArrayList;
import java.util.List;

import justfatlard.pandorical.rules.HatCommand;
import justfatlard.pandorical.rules.WorldRules;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * With the world rule off the helmet slot takes only what is made to be worn there and {@code /hat}
 * refuses; with it on the slot takes a block, the chest slot still only a chestplate, and {@code /hat}
 * swaps the held item with the hat both ways. The hat list works as a block list and as an allow list,
 * with item and block tags; shift-clicking, an armour stand, a mob, an anvil and a dispenser each put
 * what may be worn on a head, the optional ones only when asked. What a mod says something worn counts
 * as is that, to an enderman's gaze, a piglin, an anvil and a turtle shell's breath, with the rule off.
 */
public final class WearAnything implements FabricClientGameTest {

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			List<String> wrong = new ArrayList<>();

			server.runOnServer(s -> WorldRules.chooseWearAnything(s, false));
			if (server.computeOnServer(s -> headTakes(connection, new ItemStack(Items.DIRT)))) wrong.add("the helmet slot took dirt with the rule off");
			if (!server.computeOnServer(s -> headTakes(connection, new ItemStack(Items.IRON_HELMET)))) wrong.add("the helmet slot refused a helmet with the rule off");
			server.runOnServer(s -> connection.getServerPlayer().setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIRT)));
			server.runCommand("execute as @a run hat");
			if (!server.computeOnServer(s -> connection.getServerPlayer().getItemBySlot(EquipmentSlot.HEAD).isEmpty())) {
				wrong.add("/hat put something on the head with the rule off");
			}

			server.runOnServer(s -> WorldRules.chooseWearAnything(s, true));
			if (!server.computeOnServer(s -> headTakes(connection, new ItemStack(Items.DIRT)))) wrong.add("the helmet slot refused dirt with the rule on");
			if (server.computeOnServer(s -> connection.getServerPlayer().inventoryMenu
					.getSlot(InventoryMenu.ARMOR_SLOT_START + 1).mayPlace(new ItemStack(Items.DIRT)))) {
				wrong.add("the chest slot took dirt with the rule on");
			}
			server.runCommand("execute as @a run hat");
			if (!server.computeOnServer(s -> connection.getServerPlayer().getItemBySlot(EquipmentSlot.HEAD).is(Items.DIRT)
					&& connection.getServerPlayer().getMainHandItem().isEmpty())) {
				wrong.add("/hat did not put the dirt on the head");
			}
			context.waitFor(client -> client.player.getItemBySlot(EquipmentSlot.HEAD).is(Items.DIRT));
			server.runCommand("execute as @a run hat");
			if (!server.computeOnServer(s -> connection.getServerPlayer().getMainHandItem().is(Items.DIRT)
					&& connection.getServerPlayer().getItemBySlot(EquipmentSlot.HEAD).isEmpty())) {
				wrong.add("/hat did not take the dirt back off");
			}

			wrong.addAll(server.computeOnServer(s -> lists(s, connection.getServerPlayer())));
			wrong.addAll(server.computeOnServer(s -> elsewhere(s, connection.getServerPlayer())));

			server.runOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				player.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
				BlockPos front = player.blockPosition().offset(3, 0, 0);
				s.overworld().setBlockAndUpdate(front, Blocks.DISPENSER.defaultBlockState().setValue(DispenserBlock.FACING, Direction.EAST));
				((DispenserBlockEntity) s.overworld().getBlockEntity(front)).setItem(0, new ItemStack(Items.DIRT));
				ArmorStand stand = new ArmorStand(s.overworld(), front.getX() + 1.5, front.getY(), front.getZ() + 0.5);
				stand.addTag("pandorical_hat_stand");
				s.overworld().addFreshEntity(stand);
				s.overworld().setBlockAndUpdate(front.below(), Blocks.REDSTONE_BLOCK.defaultBlockState());
			});
			context.waitTicks(10);
			if (!server.computeOnServer(s -> s.overworld().getEntities(EntityTypes.ARMOR_STAND, stand -> stand.entityTags().contains("pandorical_hat_stand"))
					.stream().anyMatch(stand -> stand.getItemBySlot(EquipmentSlot.HEAD).is(Items.DIRT)))) {
				wrong.add("a dispenser did not put dirt on the armour stand in front of it");
			}

			wrong.addAll(server.computeOnServer(s -> gold(connection.getServerPlayer())));
			server.runOnServer(s -> WorldRules.chooseWearAnything(s, false));
			wrong.addAll(countedAs(context, server, connection));
			if (!wrong.isEmpty()) throw new AssertionError(String.join("; ", wrong));
		}
		System.out.println("[pandorical test] PASSED WearAnything");
	}

	/** Gold worn on the head that is not gold armour, to a piglin: a block of it, an ingot, and what a mod says holds gold. */
	private static List<String> gold(ServerPlayer player) {
		List<String> wrong = new ArrayList<>();
		justfatlard.pandorical.api.PandoricalApi.rules().wornAsGold(stack -> stack.is(Items.NAME_TAG) && stack.getHoverName().getString().equals("gilded"));
		ItemStack gilded = new ItemStack(Items.NAME_TAG);
		gilded.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("gilded"));
		Object[][] worn = {
			{new ItemStack(Items.GOLD_BLOCK), true, "a block of gold"},
			{new ItemStack(Items.GOLD_INGOT), true, "a gold ingot"},
			{gilded, true, "a name tag a mod says is gold"},
			{new ItemStack(Items.GOLDEN_HELMET), true, "a golden helmet"},
			{new ItemStack(Items.DIRT), false, "dirt"},
			{new ItemStack(Items.NAME_TAG), false, "a name tag no mod says is gold"},
		};
		for (Object[] each : worn) {
			player.setItemSlot(EquipmentSlot.HEAD, (ItemStack) each[0]);
			boolean safe = net.minecraft.world.entity.monster.piglin.PiglinAi.isWearingSafeArmor(player);
			if (safe != (Boolean) each[1]) wrong.add(each[2] + " worn on the head is " + (safe ? "" : "not ") + "gold to a piglin");
		}
		player.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
		return wrong;
	}

	/**
	 * Name tags made wearable on the head, which a mod says count, worn, as a carved pumpkin, a turtle
	 * shell and a golden helmet, each by its name; a plain wearable name tag counts as nothing.
	 */
	private static List<String> countedAs(ClientGameTestContext context, TestServerContext server, TestServerConnection connection) {
		List<String> wrong = new ArrayList<>();
		server.runOnServer(s -> justfatlard.pandorical.api.PandoricalApi.rules().wornAs(stack -> {
			if (!stack.is(Items.NAME_TAG)) return List.of();
			return switch (stack.getHoverName().getString()) {
				case "pumpkin" -> List.of(new ItemStack(Items.CARVED_PUMPKIN));
				case "shell" -> List.of(new ItemStack(Items.TURTLE_HELMET));
				case "golden" -> List.of(new ItemStack(Items.GOLDEN_HELMET));
				case "sword" -> List.of(new ItemStack(Items.IRON_SWORD));
				default -> List.of();
			};
		}));
		wrong.addAll(server.computeOnServer(s -> {
			List<String> found = new ArrayList<>();
			ServerPlayer player = connection.getServerPlayer();
			player.setItemSlot(EquipmentSlot.HEAD, wearable("plain"));
			if (!net.minecraft.world.entity.LivingEntity.PLAYER_NOT_WEARING_DISGUISE_ITEM.test(player)) found.add("a name tag counting as nothing hid the wearer's gaze");
			if (net.minecraft.world.entity.monster.piglin.PiglinAi.isWearingSafeArmor(player)) found.add("a name tag counting as nothing was gold to a piglin");
			player.setItemSlot(EquipmentSlot.HEAD, wearable("pumpkin"));
			if (net.minecraft.world.entity.LivingEntity.PLAYER_NOT_WEARING_DISGUISE_ITEM.test(player)) found.add("a name tag counting as a carved pumpkin did not hide the wearer's gaze");
			player.setItemSlot(EquipmentSlot.HEAD, wearable("golden"));
			if (!net.minecraft.world.entity.monster.piglin.PiglinAi.isWearingSafeArmor(player)) found.add("a name tag counting as a golden helmet was not gold to a piglin");

			player.setGameMode(GameType.SURVIVAL);
			player.experienceLevel = 30;
			Holder<Enchantment> respiration = s.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.RESPIRATION);
			AnvilMenu anvil = new AnvilMenu(0, player.getInventory());
			anvil.getSlot(0).set(wearable("shell"));
			anvil.getSlot(1).set(EnchantmentHelper.createBook(new EnchantmentInstance(respiration, 1)));
			anvil.createResult();
			if (EnchantmentHelper.getItemEnchantmentLevel(respiration, anvil.getSlot(2).getItem()) != 1) found.add("an anvil did not put respiration on a name tag counting as a turtle shell");
			anvil.getSlot(0).set(wearable("plain"));
			anvil.createResult();
			if (EnchantmentHelper.getItemEnchantmentLevel(respiration, anvil.getSlot(2).getItem()) != 0) found.add("an anvil put respiration on a name tag counting as nothing");
			anvil.getSlot(0).set(ItemStack.EMPTY);
			anvil.getSlot(1).set(ItemStack.EMPTY);

			// Held: an enchanting table offers what counts as a sword a sword's enchantments, and nothing to what counts as nothing.
			Holder<Enchantment> smite = s.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SMITE);
			var table = s.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).get(net.minecraft.tags.EnchantmentTags.IN_ENCHANTING_TABLE).orElseThrow();
			if (EnchantmentHelper.getAvailableEnchantmentResults(30, wearable("sword"), table.stream()).stream().noneMatch(offer -> offer.enchantment().equals(smite))) {
				found.add("an enchanting table offered a name tag counting as an iron sword no smite");
			}
			if (!EnchantmentHelper.getAvailableEnchantmentResults(30, wearable("plain"), table.stream()).isEmpty()) found.add("an enchanting table offered a name tag counting as nothing an enchantment");
			player.setGameMode(GameType.CREATIVE);

			player.removeEffect(net.minecraft.world.effect.MobEffects.WATER_BREATHING);
			player.setItemSlot(EquipmentSlot.HEAD, wearable("shell"));
			return found;
		}));
		context.waitTicks(3);
		if (!server.computeOnServer(s -> connection.getServerPlayer().hasEffect(net.minecraft.world.effect.MobEffects.WATER_BREATHING))) {
			wrong.add("a name tag counting as a turtle shell gave no breath above water");
		}
		server.runOnServer(s -> {
			connection.getServerPlayer().setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
			connection.getServerPlayer().removeEffect(net.minecraft.world.effect.MobEffects.WATER_BREATHING);
		});
		// In survival: a creative swing does not sweep, whatever is in hand.
		server.runOnServer(s -> connection.getServerPlayer().setGameMode(GameType.SURVIVAL));
		if (!sweeps(context, server, connection, wearable("sword"))) wrong.add("a full swing of a name tag counting as an iron sword did not sweep");
		if (sweeps(context, server, connection, wearable("plain"))) wrong.add("a full swing of a name tag counting as nothing swept");
		server.runOnServer(s -> connection.getServerPlayer().setGameMode(GameType.CREATIVE));
		return wrong;
	}

	/** Whether a full swing of this, on the ground, at one zombie also hurts another beside it. */
	private static boolean sweeps(ClientGameTestContext context, TestServerContext server, TestServerConnection connection, ItemStack held) {
		Zombie[] targets = new Zombie[2];
		server.runOnServer(s -> {
			ServerPlayer player = connection.getServerPlayer();
			player.setItemInHand(InteractionHand.MAIN_HAND, held);
			for (int i = 0; i < 2; i++) {
				targets[i] = EntityTypes.ZOMBIE.create(s.overworld(), EntitySpawnReason.COMMAND);
				targets[i].setNoAi(true);
				// Kept from burning in the daylight: for a moment after each burn a zombie takes no
				// hit that is not harder, and a sweep's is no harder, so it would pass unfelt.
				targets[i].addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.FIRE_RESISTANCE, net.minecraft.world.effect.MobEffectInstance.INFINITE_DURATION));
				targets[i].snapTo(player.getX() + i, player.getY(), player.getZ() + 2, 0, 0);
				s.overworld().addFreshEntity(targets[i]);
			}
		});
		int until = server.computeOnServer(MinecraftServer::getTickCount) + 2;
		for (int i = 0; i < 400 && server.computeOnServer(MinecraftServer::getTickCount) < until; i++) context.waitTick();
		return server.computeOnServer(s -> {
			float beside = targets[1].getHealth();
			// Charged, still, grounded and not sprinting, as a sweep asks: set rather than waited for,
			// since on the server they follow the client's packets, not the test's waits.
			ServerPlayer player = connection.getServerPlayer();
			((justfatlard.pandorical.mixin.AttackChargeAccessor) player).pandorical$setAttackStrengthTicker(100);
			player.setOnGround(true);
			player.resetFallDistance();
			player.setSprinting(false);
			player.setKnownMovement(net.minecraft.world.phys.Vec3.ZERO);
			player.attack(targets[0]);
			boolean swept = targets[1].getHealth() < beside;
			for (Zombie zombie : targets) zombie.discard();
			connection.getServerPlayer().setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
			return swept;
		});
	}

	/** A name tag by this name, worn on the head as a helmet is: what counts as equipped is what sits in its own slot. */
	private static ItemStack wearable(String name) {
		ItemStack tag = new ItemStack(Items.NAME_TAG);
		tag.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal(name));
		tag.set(net.minecraft.core.component.DataComponents.EQUIPPABLE, net.minecraft.world.item.equipment.Equippable.builder(EquipmentSlot.HEAD).build());
		return tag;
	}

	/** The hat list as a block list, as an allow list, and with a tag only blocks carry. */
	private static List<String> lists(MinecraftServer server, ServerPlayer player) {
		List<String> wrong = new ArrayList<>();
		InventoryMenu menu = player.inventoryMenu;
		WorldRules.chooseHatList(server, List.of("dirt"));
		WorldRules.chooseHatListAllows(server, false);
		if (menu.getSlot(InventoryMenu.ARMOR_SLOT_START).mayPlace(new ItemStack(Items.DIRT))) wrong.add("the helmet slot took dirt the list blocks");
		if (!menu.getSlot(InventoryMenu.ARMOR_SLOT_START).mayPlace(new ItemStack(Items.STONE))) wrong.add("the helmet slot refused stone the list does not block");
		WorldRules.chooseHatList(server, List.of("#minecraft:mineable/pickaxe", "#minecraft:wool"));
		WorldRules.chooseHatListAllows(server, true);
		if (!menu.getSlot(InventoryMenu.ARMOR_SLOT_START).mayPlace(new ItemStack(Items.STONE))) wrong.add("the helmet slot refused stone, in a block tag the list allows");
		if (!menu.getSlot(InventoryMenu.ARMOR_SLOT_START).mayPlace(new ItemStack(Items.WOOL.white()))) wrong.add("the helmet slot refused wool, in an item tag the list allows");
		if (menu.getSlot(InventoryMenu.ARMOR_SLOT_START).mayPlace(new ItemStack(Items.DIRT))) wrong.add("the helmet slot took dirt the list does not allow");
		player.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIRT));
		player.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
		if (HatCommand.swap(player) == null) wrong.add("/hat put on dirt the list does not allow");
		player.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
		WorldRules.chooseHatList(server, List.of());
		WorldRules.chooseHatListAllows(server, false);
		return wrong;
	}

	/** Shift-clicking, an armour stand, a mob picking up loot, and an anvil. */
	private static List<String> elsewhere(MinecraftServer server, ServerPlayer player) {
		List<String> wrong = new ArrayList<>();
		ServerLevel level = server.overworld();
		player.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
		player.getInventory().setItem(InventoryMenu.INV_SLOT_START, new ItemStack(Items.DIRT));
		player.inventoryMenu.quickMoveStack(player, InventoryMenu.INV_SLOT_START);
		if (!player.getItemBySlot(EquipmentSlot.HEAD).isEmpty()) wrong.add("shift-clicking put dirt on the head with that off");
		WorldRules.chooseHatShiftClick(server, true);
		player.getInventory().setItem(InventoryMenu.INV_SLOT_START, new ItemStack(Items.DIRT));
		player.inventoryMenu.quickMoveStack(player, InventoryMenu.INV_SLOT_START);
		if (!player.getItemBySlot(EquipmentSlot.HEAD).is(Items.DIRT)) wrong.add("shift-clicking did not put dirt on the head with that on");
		WorldRules.chooseHatShiftClick(server, false);
		player.getInventory().clearContent();

		ArmorStand stand = new ArmorStand(level, player.getX(), player.getY(), player.getZ());
		player.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIRT));
		stand.interact(player, InteractionHand.MAIN_HAND, new Vec3(0, 1.8, 0));
		if (!stand.getItemBySlot(EquipmentSlot.HEAD).is(Items.DIRT)) wrong.add("using dirt on an armour stand's head did not put it there");

		Zombie bare = EntityTypes.ZOMBIE.create(level, EntitySpawnReason.COMMAND);
		bare.equipItemIfPossible(level, new ItemStack(Items.DIRT));
		if (!bare.getItemBySlot(EquipmentSlot.HEAD).isEmpty()) wrong.add("a mob wore dirt with that off");
		WorldRules.chooseHatMobs(server, true);
		Zombie wearer = EntityTypes.ZOMBIE.create(level, EntitySpawnReason.COMMAND);
		wearer.equipItemIfPossible(level, new ItemStack(Items.DIRT));
		if (!wearer.getItemBySlot(EquipmentSlot.HEAD).is(Items.DIRT)) wrong.add("a mob did not wear dirt with that on");
		WorldRules.chooseHatMobs(server, false);

		player.setGameMode(GameType.SURVIVAL);
		player.experienceLevel = 30;
		Holder<Enchantment> binding = server.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.BINDING_CURSE);
		AnvilMenu anvil = new AnvilMenu(0, player.getInventory());
		anvil.getSlot(0).set(new ItemStack(Items.DIRT));
		anvil.getSlot(1).set(EnchantmentHelper.createBook(new EnchantmentInstance(binding, 1)));
		anvil.createResult();
		if (EnchantmentHelper.getItemEnchantmentLevel(binding, anvil.getSlot(2).getItem()) != 1) wrong.add("an anvil did not put binding on dirt");
		player.setGameMode(GameType.CREATIVE);
		player.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
		return wrong;
	}

	private static boolean headTakes(TestServerConnection connection, ItemStack stack) {
		return connection.getServerPlayer().inventoryMenu.getSlot(InventoryMenu.ARMOR_SLOT_START).mayPlace(stack);
	}
}
