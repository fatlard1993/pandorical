package justfatlard.pandorical.gametest;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DynamicOps;
import justfatlard.pandorical.api.Home;
import justfatlard.pandorical.api.Pack;
import justfatlard.pandorical.api.PandoricalApi;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

/**
 * A pack put aside at a door comes back whole: every slot, what was on the pointer and in the little
 * crafting grid, another mod's added slot, experience, effects, health and hunger, game mode and
 * flight. It survives being saved and read back, as it is in a player's file; it reads the visits the
 * suite's mods saved before they shared it; and one item nobody can read any more costs nothing else.
 */
public final class PacksComeBack implements FabricClientGameTest {

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, "pandorical", session -> {
			AtomicReference<String> complaint = new AtomicReference<>();
			session.onServer(server -> {
				ServerPlayer player = session.player();
				try {
					roundTrip(server, player);
					savedShapes(server);
					unreadable(server, player);
				} catch (AssertionError e) {
					complaint.set(e.getMessage());
				} finally {
					tidy(player);
				}
			});
			check(complaint.get() == null, complaint.get());
		});
	}

	private static void roundTrip(MinecraftServer server, ServerPlayer player) {
		tidy(player);
		Inventory inventory = player.getInventory();
		player.setGameMode(GameType.SURVIVAL);
		inventory.setItem(0, new ItemStack(Items.DIAMOND, 3));
		inventory.setItem(20, new ItemStack(Items.COBBLESTONE, 64));
		player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
		inventory.setItem(Inventory.SLOT_OFFHAND, new ItemStack(Items.SHIELD));
		player.inventoryMenu.setCarried(new ItemStack(Items.APPLE, 2));
		player.inventoryMenu.getCraftSlots().setItem(0, new ItemStack(Items.OAK_PLANKS, 4));
		player.inventoryMenu.getCraftSlots().setItem(3, new ItemStack(Items.STICK));
		PandoricalApi.playerInventory().setSlot(player, GateContent.POCKET, 0, new ItemStack(Items.COMPASS));
		player.giveExperienceLevels(7);
		player.addEffect(new MobEffectInstance(MobEffects.SPEED, 6000, 1));
		player.setHealth(7);
		player.getFoodData().setFoodLevel(9);
		player.getFoodData().setSaturation(1);
		player.setAirSupply(100);
		player.setRemainingFireTicks(40);
		player.getAbilities().mayfly = true;
		player.onUpdateAbilities();

		Pack pack = Pack.take(player, EnumSet.allOf(Pack.Part.class));

		check(inventory.isEmpty(), "taking the inventory empties it");
		check(player.inventoryMenu.getCarried().isEmpty(), "taking the hands empties the pointer");
		check(player.inventoryMenu.getCraftSlots().isEmpty(), "and the little crafting grid");
		check(PandoricalApi.playerInventory().getSlot(player, GateContent.POCKET, 0).isEmpty(), "and another mod's added slot");
		check(player.experienceLevel == 0, "taking experience leaves none");
		check(player.getActiveEffects().isEmpty(), "taking effects stops them");
		check(player.getHealth() == player.getMaxHealth() && player.getFoodData().getFoodLevel() == 20
			&& player.getRemainingFireTicks() <= 0, "taking vitals leaves them healed, fed and not burning");
		check(!player.getAbilities().mayfly, "taking flight grounds them");

		// The visit: another mode, the room's own things, the room's own effects.
		player.setGameMode(GameType.CREATIVE);
		inventory.setItem(0, new ItemStack(Items.DIRT));
		inventory.setItem(5, new ItemStack(Items.GOLD_INGOT));
		player.inventoryMenu.setCarried(new ItemStack(Items.SAND));
		player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 6000));

		// Saved and read back, as in a player's file.
		DynamicOps<Tag> ops = server.registryAccess().createSerializationContext(NbtOps.INSTANCE);
		Tag saved = Pack.CODEC.encodeStart(ops, pack).getOrThrow();
		Pack loaded = Pack.CODEC.parse(ops, saved).getOrThrow();
		check(loaded.parts().equals(EnumSet.allOf(Pack.Part.class)), "every part is still taken once read back: " + loaded.parts());

		loaded.restore(player, true, stack -> stack.is(Items.GOLD_INGOT));

		check(inventory.getItem(0).is(Items.DIAMOND) && inventory.getItem(0).getCount() == 3, "the diamonds are back in their slot");
		check(inventory.getItem(20).is(Items.COBBLESTONE) && inventory.getItem(20).getCount() == 64, "the cobblestone too");
		check(player.getItemBySlot(EquipmentSlot.HEAD).is(Items.IRON_HELMET), "the helmet back on their head");
		check(inventory.getItem(Inventory.SLOT_OFFHAND).is(Items.SHIELD), "the shield back in the off hand");
		check(count(inventory, Items.APPLE) == 2, "what was on the pointer comes back into the pack");
		check(count(inventory, Items.OAK_PLANKS) == 4 && count(inventory, Items.STICK) == 1, "what was in the crafting grid too");
		check(count(inventory, Items.DIRT) == 0 && count(inventory, Items.SAND) == 0
			&& player.inventoryMenu.getCarried().isEmpty(), "the room's own things are gone, pointer and all");
		check(count(inventory, Items.GOLD_INGOT) == 1, "what the door lets out comes with them");
		check(PandoricalApi.playerInventory().getSlot(player, GateContent.POCKET, 0).is(Items.COMPASS), "the compass is back in its added slot");
		check(player.experienceLevel == 7, "their experience is back: " + player.experienceLevel);
		check(player.hasEffect(MobEffects.SPEED) && !player.hasEffect(MobEffects.SLOWNESS), "their own effect is back, the room's gone");
		check(player.gameMode() == GameType.SURVIVAL, "their game mode is back: " + player.gameMode());
		check(player.getHealth() == 7 && player.getFoodData().getFoodLevel() == 9 && player.getAirSupply() == 100
			&& player.getRemainingFireTicks() == 40, "health, hunger, air and burning as they went in: a visit is not a free heal: "
			+ player.getHealth() + " " + player.getFoodData().getFoodLevel() + " " + player.getAirSupply() + " " + player.getRemainingFireTicks());
		check(player.getAbilities().mayfly, "and their flight");
	}

	/** The shapes the suite's mods saved their visits in before Pandorical had a pack, read as they are. */
	private static void savedShapes(MinecraftServer server) {
		DynamicOps<Tag> ops = server.registryAccess().createSerializationContext(NbtOps.INSTANCE);
		Tag home = Home.CODEC.encodeStart(ops, new Home(Level.OVERWORLD, 1.5, 64, -2.5, 90, 10)).getOrThrow();

		// Learning Blocks: a kit with the pointer at -1, experience, effects, vitals.
		CompoundTag learning = new CompoundTag();
		learning.put("home", home);
		learning.put("kit", slots(ops, List.of(new Pack.Slot(0, new ItemStack(Items.DIAMOND, 2)), new Pack.Slot(Pack.CURSOR, new ItemStack(Items.APPLE)))));
		learning.put("experience", encode(ops, Pack.Experience.CODEC, new Pack.Experience(3, 0.5F, 20)));
		learning.putString("game_mode", "creative");
		ListTag effects = new ListTag();
		effects.add(encode(ops, MobEffectInstance.CODEC, new MobEffectInstance(MobEffects.SPEED, 100)));
		learning.put("effects", effects);
		learning.put("vitals", encode(ops, Pack.Vitals.CODEC, new Pack.Vitals(5, 6, 1, 300, 0)));
		learning.putInt("lessons", 2);
		Pack lb = Pack.mapCodec("kit").codec().parse(ops, learning).getOrThrow();
		check(lb.parts().equals(EnumSet.of(Pack.Part.INVENTORY, Pack.Part.HANDS, Pack.Part.XP, Pack.Part.GAME_MODE,
			Pack.Part.EFFECTS, Pack.Part.VITALS)), "a classroom visit reads as what it took: " + lb.parts());
		check(lb.items().size() == 2 && lb.experience().levels() == 3 && lb.effects().size() == 1
			&& lb.vitals().health() == 5 && lb.savedGameMode() == GameType.CREATIVE, "with everything it held");
		CompoundTag again = (CompoundTag) Pack.mapCodec("kit").codec().encodeStart(ops, lb).getOrThrow();
		check(again.contains("kit") && !again.contains("items") && again.contains("vitals"), "and is written back under the same names");
		check(Home.CODEC.parse(ops, learning.get("home")).getOrThrow().x() == 1.5, "its home reads as a Home");

		// PvP Dimensions: a stash, experience, added slots, a game mode.
		CompoundTag pvp = new CompoundTag();
		pvp.putString("arena", "a1");
		pvp.put("home", home);
		pvp.put("stash", slots(ops, List.of(new Pack.Slot(36, new ItemStack(Items.IRON_BOOTS)))));
		pvp.put("experience", encode(ops, Pack.Experience.CODEC, new Pack.Experience(1, 0, 7)));
		pvp.putString("game_mode", "survival");
		ListTag added = new ListTag();
		added.add(encode(ops, Pack.Added.CODEC, new Pack.Added(GateContent.POCKET, 0, new ItemStack(Items.COMPASS))));
		pvp.put("added", added);
		Pack arena = Pack.mapCodec("stash").codec().parse(ops, pvp).getOrThrow();
		check(arena.parts().equals(EnumSet.of(Pack.Part.INVENTORY, Pack.Part.HANDS, Pack.Part.XP, Pack.Part.GAME_MODE,
			Pack.Part.ADDED_SLOTS)), "an arena visit reads as what it took: " + arena.parts());
		check(arena.added().size() == 1 && arena.added().get(0).stack().is(Items.COMPASS), "its added slots too");

		// An arena that kept nothing aside: no stash, so restoring it leaves the pack alone.
		CompoundTag open = new CompoundTag();
		open.putString("arena", "a2");
		open.put("home", home);
		open.putString("game_mode", "adventure");
		Pack kept = Pack.mapCodec("stash").codec().parse(ops, open).getOrThrow();
		check(kept.parts().equals(Set.of(Pack.Part.GAME_MODE)), "an arena that took nothing reads as taking nothing: " + kept.parts());

		// Minicraft: a stash, a game mode, flight.
		CompoundTag workshop = new CompoundTag();
		workshop.putInt("plot", 4);
		workshop.put("home", home);
		workshop.put("stash", slots(ops, List.of(new Pack.Slot(3, new ItemStack(Items.BRICK, 9)))));
		workshop.putString("game_mode", "survival");
		workshop.putBoolean("may_fly", true);
		Pack mc = Pack.mapCodec("stash").codec().parse(ops, workshop).getOrThrow();
		check(mc.parts().equals(EnumSet.of(Pack.Part.INVENTORY, Pack.Part.HANDS, Pack.Part.GAME_MODE, Pack.Part.FLIGHT))
			&& mc.flight().mayFly(), "a workshop visit reads as what it took: " + mc.parts());
	}

	/** One item from a mod since removed comes back as a stand-in, and nothing else is lost. */
	private static void unreadable(MinecraftServer server, ServerPlayer player) {
		DynamicOps<Tag> ops = server.registryAccess().createSerializationContext(NbtOps.INSTANCE);
		CompoundTag missing = new CompoundTag();
		missing.putString("id", "gone-mod:relic");
		missing.putInt("count", 1);
		ListTag items = new ListTag();
		items.add(slot(0, encode(ops, ItemStack.CODEC, new ItemStack(Items.DIAMOND))));
		items.add(slot(1, missing));
		items.add(slot(2, encode(ops, ItemStack.CODEC, new ItemStack(Items.EMERALD, 5))));
		ListTag effects = new ListTag();
		CompoundTag hex = new CompoundTag();
		hex.putString("id", "gone-mod:hex");
		hex.putInt("duration", 100);
		effects.add(hex);
		effects.add(encode(ops, MobEffectInstance.CODEC, new MobEffectInstance(MobEffects.HASTE, 100)));
		CompoundTag saved = new CompoundTag();
		saved.put("items", items);
		saved.put("effects", effects);

		var read = Pack.CODEC.parse(ops, saved);
		check(read.isSuccess(), "a pack with one unreadable item still reads: " + read.error().map(Object::toString).orElse(""));
		Pack pack = read.getOrThrow();
		check(pack.items().size() == 3, "all three slots are there: " + pack.items().size());
		check(pack.items().get(0).stack().is(Items.DIAMOND) && pack.items().get(2).stack().getCount() == 5, "the readable items are untouched");
		ItemStack standIn = pack.items().get(1).stack();
		check(standIn.is(Items.PAPER) && standIn.getHoverName().getString().contains("gone-mod:relic"), "the lost one is a stand-in naming it");
		check(pack.effects().size() == 1 && pack.effects().get(0).is(MobEffects.HASTE), "an effect nobody can read is left out, the rest kept");

		CompoundTag written = (CompoundTag) Pack.CODEC.encodeStart(ops, pack).getOrThrow();
		Tag back = ((CompoundTag) written.getListOrEmpty("items").get(1)).get("item");
		check(missing.equals(back), "the stand-in is written back exactly as the item was saved: " + back);

		tidy(player);
		pack.restore(player, true);
		Inventory inventory = player.getInventory();
		check(count(inventory, Items.DIAMOND) == 1 && count(inventory, Items.EMERALD) == 5 && count(inventory, Items.PAPER) == 1,
			"handed back, the player gets the rest and the stand-in");
	}

	private static Tag encode(DynamicOps<Tag> ops, Codec<?> codec, Object value) {
		@SuppressWarnings("unchecked") Codec<Object> any = (Codec<Object>) codec;
		return any.encodeStart(ops, value).getOrThrow();
	}

	private static ListTag slots(DynamicOps<Tag> ops, List<Pack.Slot> slots) {
		ListTag list = new ListTag();
		for (Pack.Slot one : slots) list.add(slot(one.slot(), encode(ops, ItemStack.CODEC, one.stack())));
		return list;
	}

	private static CompoundTag slot(int index, Tag item) {
		CompoundTag slot = new CompoundTag();
		slot.putInt("slot", index);
		slot.put("item", item);
		return slot;
	}

	private static int count(Inventory inventory, Item item) {
		int total = 0;
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			ItemStack stack = inventory.getItem(i);
			if (stack.is(item)) total += stack.getCount();
		}
		return total;
	}

	private static void tidy(ServerPlayer player) {
		player.getInventory().clearContent();
		player.inventoryMenu.setCarried(ItemStack.EMPTY);
		player.inventoryMenu.getCraftSlots().clearContent();
		PandoricalApi.playerInventory().setSlot(player, GateContent.POCKET, 0, ItemStack.EMPTY);
		player.removeAllEffects();
		player.setExperienceLevels(0);
		player.setRemainingFireTicks(0);
		player.setAirSupply(player.getMaxAirSupply());
		player.setHealth(player.getMaxHealth());
		player.getFoodData().setFoodLevel(20);
	}

	private static void check(boolean ok, String complaint) {
		if (!ok) throw new AssertionError(complaint);
	}
}
