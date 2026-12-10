package justfatlard.pandorical.api;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import justfatlard.pandorical.realm.Lenient;
import net.minecraft.network.protocol.game.ClientboundSetExperiencePacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Prediction;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Everything a player carries in with them, put aside at a door and handed back at the way out:
 * what {@link #take} took, for {@link #restore} to give back. Which {@link Part}s were taken is
 * part of the pack, so a restore hands back exactly those and leaves the rest alone.
 *
 * <p>Kept on the player by the mod that took it, in its own attachment, written in the same save
 * as the inventory it came out of, so a crash can lose neither and double neither.
 *
 * <p>One item that will not read (its mod since removed) never takes the rest with it: it comes back
 * as a piece of paper named for it, holding it as saved, and is written back exactly as it was, so
 * the item returns the day its mod does. New in 15.46.
 */
public record Pack(Set<Part> parts, List<Slot> items, List<Added> added, Experience experience,
		List<MobEffectInstance> effects, Vitals vitals, String gameMode, Flight flight) {

	public enum Part {
		/** The inventory's slots, armour and off hand included. Taken: emptied. */
		INVENTORY,
		/** What is on the pointer and in the 2x2 crafting grid. Taken: emptied. Handed back into the pack. */
		HANDS,
		/** The slots other mods add to the inventory screen through Pandorical (a map, a compass). Taken: emptied. */
		ADDED_SLOTS,
		/** Experience. Taken: none. */
		XP,
		/** Effects running. Taken: none. */
		EFFECTS,
		/** Health, hunger, air and burning. Taken: full health and food, full air, not burning. */
		VITALS,
		/** The game mode, remembered; the door sets the one it wants. */
		GAME_MODE,
		/** Whether they may fly and are flying. Taken: neither, outside creative and spectator. */
		FLIGHT
	}

	/** A slot in {@link #items}: the inventory's own index, or {@link #CURSOR}, or {@link #CRAFTING} downwards. */
	public static final int CURSOR = -1;
	/** The first of the 2x2 crafting grid's four slots in {@link #items}; the others follow at -3, -4, -5. */
	public static final int CRAFTING = -2;

	/** One slot and what was in it. */
	public record Slot(int slot, ItemStack stack) {
		public static final Codec<Slot> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.INT.fieldOf("slot").forGetter(Slot::slot),
			Lenient.ITEM.fieldOf("item").forGetter(Slot::stack)
		).apply(instance, Slot::new));
	}

	/** What one of another mod's added inventory slots held. */
	public record Added(Identifier namespace, int slot, ItemStack stack) {
		public static final Codec<Added> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Identifier.CODEC.fieldOf("namespace").forGetter(Added::namespace),
			Codec.INT.fieldOf("slot").forGetter(Added::slot),
			Lenient.ITEM.fieldOf("item").forGetter(Added::stack)
		).apply(instance, Added::new));
	}

	public record Experience(int levels, float progress, int total) {
		public static final Experience NONE = new Experience(0, 0, 0);
		public static final Codec<Experience> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.INT.fieldOf("levels").forGetter(Experience::levels),
			Codec.FLOAT.fieldOf("progress").forGetter(Experience::progress),
			Codec.INT.fieldOf("total").forGetter(Experience::total)
		).apply(instance, Experience::new));

		public static Experience of(ServerPlayer player) {
			return new Experience(player.experienceLevel, player.experienceProgress, player.totalExperience);
		}

		/**
		 * Set outright and sent outright: the game resends experience only when the total changes, and
		 * one handed back onto the same total would otherwise leave the bar wrong.
		 */
		public void restore(ServerPlayer player) {
			player.experienceLevel = levels;
			player.experienceProgress = progress;
			player.totalExperience = total;
			player.connection.send(new ClientboundSetExperiencePacket(progress, total, levels));
		}
	}

	/** A negative health is "not kept". */
	public record Vitals(float health, int food, float saturation, int air, int fire) {
		public static final Vitals NONE = new Vitals(-1, 20, 5, 300, 0);
		public static final Codec<Vitals> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.FLOAT.fieldOf("health").forGetter(Vitals::health),
			Codec.INT.fieldOf("food").forGetter(Vitals::food),
			Codec.FLOAT.fieldOf("saturation").forGetter(Vitals::saturation),
			Codec.INT.fieldOf("air").forGetter(Vitals::air),
			Codec.INT.fieldOf("fire").forGetter(Vitals::fire)
		).apply(instance, Vitals::new));

		public static Vitals of(ServerPlayer player) {
			return new Vitals(player.getHealth(), player.getFoodData().getFoodLevel(), player.getFoodData().getSaturationLevel(),
				player.getAirSupply(), player.getRemainingFireTicks());
		}

		public void restore(ServerPlayer player) {
			if (health < 0) return;
			player.setHealth(Math.max(1.0F, Math.min(health, player.getMaxHealth())));
			player.getFoodData().setFoodLevel(food);
			player.getFoodData().setSaturation(saturation);
			player.setAirSupply(air);
			player.setRemainingFireTicks(fire);
		}
	}

	public record Flight(boolean mayFly, boolean flying) {
		public static final Flight NONE = new Flight(false, false);
	}

	public Pack {
		parts = parts.isEmpty() ? Set.of() : Set.copyOf(EnumSet.copyOf(parts));
		items = List.copyOf(items);
		added = List.copyOf(added);
		effects = List.copyOf(effects);
	}

	public boolean has(Part part) {
		return parts.contains(part);
	}

	/** The game mode to hand back, or survival where the saved name no longer means anything. */
	public GameType savedGameMode() {
		return GameType.byName(gameMode, GameType.SURVIVAL);
	}

	/** Every item in it, in its pack, hands and added slots, copied. */
	public List<ItemStack> stacks() {
		List<ItemStack> all = new ArrayList<>();
		for (Slot slot : items) if (!slot.stack().isEmpty()) all.add(slot.stack().copy());
		for (Added one : added) if (!one.stack().isEmpty()) all.add(one.stack().copy());
		return all;
	}

	// --- Saving ---

	/** Saved with Pandorical's own field names. */
	public static final MapCodec<Pack> MAP_CODEC = mapCodec("items");
	public static final Codec<Pack> CODEC = MAP_CODEC.codec();

	/**
	 * Saved inline in a mod's own record, the item list under {@code itemsField}: {@code "stash"} for
	 * PvP Dimensions and Minicraft, {@code "kit"} for Learning Blocks. The rest have the names all three
	 * already use ({@code added}, {@code experience}, {@code effects}, {@code vitals}, {@code game_mode},
	 * {@code may_fly}), so a mod reads the visits it saved before it moved onto this.
	 *
	 * <p>Which parts were taken is written as {@code parts}; on a record saved before that, the
	 * fields present say: an item list is {@link Part#INVENTORY} and {@link Part#HANDS}.
	 */
	public static MapCodec<Pack> mapCodec(String itemsField) {
		return RecordCodecBuilder.mapCodec(instance -> instance.group(
			Lenient.dropping(Codec.STRING, "A pack's part").optionalFieldOf("parts").forGetter(pack -> Optional.of(
				pack.parts.stream().map(part -> part.name().toLowerCase(Locale.ROOT)).sorted().toList())),
			Lenient.dropping(Slot.CODEC, "A slot put aside").optionalFieldOf(itemsField).forGetter(pack ->
				pack.has(Part.INVENTORY) || pack.has(Part.HANDS) ? Optional.of(pack.items) : Optional.empty()),
			Lenient.dropping(Added.CODEC, "An added slot put aside").optionalFieldOf("added").forGetter(pack ->
				pack.has(Part.ADDED_SLOTS) ? Optional.of(pack.added) : Optional.empty()),
			Experience.CODEC.optionalFieldOf("experience").forGetter(pack ->
				pack.has(Part.XP) ? Optional.of(pack.experience) : Optional.empty()),
			Lenient.dropping(MobEffectInstance.CODEC, "An effect put aside").optionalFieldOf("effects").forGetter(pack ->
				pack.has(Part.EFFECTS) ? Optional.of(pack.effects) : Optional.empty()),
			Vitals.CODEC.optionalFieldOf("vitals").forGetter(pack ->
				pack.has(Part.VITALS) ? Optional.of(pack.vitals) : Optional.empty()),
			Codec.STRING.optionalFieldOf("game_mode").forGetter(pack ->
				pack.has(Part.GAME_MODE) ? Optional.of(pack.gameMode) : Optional.empty()),
			Codec.BOOL.optionalFieldOf("may_fly").forGetter(pack ->
				pack.has(Part.FLIGHT) ? Optional.of(pack.flight.mayFly()) : Optional.empty()),
			Codec.BOOL.optionalFieldOf("flying").forGetter(pack ->
				pack.has(Part.FLIGHT) ? Optional.of(pack.flight.flying()) : Optional.empty())
		).apply(instance, Pack::read));
	}

	private static Pack read(Optional<List<String>> named, Optional<List<Slot>> items, Optional<List<Added>> added,
			Optional<Experience> experience, Optional<List<MobEffectInstance>> effects, Optional<Vitals> vitals,
			Optional<String> gameMode, Optional<Boolean> mayFly, Optional<Boolean> flying) {
		EnumSet<Part> parts = EnumSet.noneOf(Part.class);
		if (named.isPresent()) {
			for (String name : named.get()) {
				try {
					parts.add(Part.valueOf(name.toUpperCase(Locale.ROOT)));
				} catch (IllegalArgumentException unknown) {
					// A part from a newer Pandorical: what this one cannot hand back, it leaves.
				}
			}
		} else {
			if (items.isPresent()) {
				parts.add(Part.INVENTORY);
				parts.add(Part.HANDS);
			}
			if (added.isPresent()) parts.add(Part.ADDED_SLOTS);
			if (experience.isPresent()) parts.add(Part.XP);
			if (effects.isPresent()) parts.add(Part.EFFECTS);
			if (vitals.isPresent()) parts.add(Part.VITALS);
			if (gameMode.isPresent()) parts.add(Part.GAME_MODE);
			if (mayFly.isPresent()) parts.add(Part.FLIGHT);
		}
		return new Pack(parts, items.orElse(List.of()), added.orElse(List.of()), experience.orElse(Experience.NONE),
			effects.orElse(List.of()), vitals.orElse(Vitals.NONE), gameMode.orElse("survival"),
			new Flight(mayFly.orElse(false), flying.orElse(false)));
	}

	// --- Taking and handing back ---

	public static Pack take(ServerPlayer player, Part... parts) {
		return take(player, parts.length == 0 ? Set.of() : EnumSet.of(parts[0], parts));
	}

	/**
	 * What the player has of these parts, and those parts emptied (see each {@link Part}). A window
	 * left open is closed first, so a crafting table's grid comes into the pack and goes aside with it.
	 */
	public static Pack take(ServerPlayer player, Set<Part> parts) {
		boolean inventory = parts.contains(Part.INVENTORY);
		boolean hands = parts.contains(Part.HANDS);
		if ((inventory || hands) && player.containerMenu != player.inventoryMenu) player.closeContainer();

		List<Slot> items = new ArrayList<>();
		Inventory pack = player.getInventory();
		if (inventory) {
			for (int slot = 0; slot < pack.getContainerSize(); slot++) {
				ItemStack stack = pack.getItem(slot);
				if (!stack.isEmpty()) items.add(new Slot(slot, stack.copy()));
			}
		}
		if (hands) {
			ItemStack carried = player.inventoryMenu.getCarried();
			if (!carried.isEmpty()) items.add(new Slot(CURSOR, carried.copy()));
			var grid = player.inventoryMenu.getCraftSlots();
			for (int i = 0; i < grid.getContainerSize(); i++) {
				ItemStack stack = grid.getItem(i);
				if (!stack.isEmpty()) items.add(new Slot(CRAFTING - i, stack.copy()));
			}
		}
		List<Added> added = parts.contains(Part.ADDED_SLOTS) ? takeAdded(player) : List.of();
		Experience experience = Experience.of(player);
		List<MobEffectInstance> effects = new ArrayList<>();
		for (MobEffectInstance effect : player.getActiveEffects()) effects.add(new MobEffectInstance(effect));
		Vitals vitals = Vitals.of(player);
		String gameMode = player.gameMode().getName();
		Flight flight = new Flight(player.getAbilities().mayfly, player.getAbilities().flying);

		if (inventory) pack.clearContent();
		if (hands) clearHands(player);
		if (parts.contains(Part.XP)) Experience.NONE.restore(player);
		if (parts.contains(Part.EFFECTS)) player.removeAllEffects();
		if (parts.contains(Part.VITALS)) {
			player.setHealth(player.getMaxHealth());
			player.getFoodData().setFoodLevel(20);
			player.getFoodData().setSaturation(5);
			player.setAirSupply(player.getMaxAirSupply());
			player.setRemainingFireTicks(0);
		}
		if (parts.contains(Part.FLIGHT) && !player.gameMode().isCreative() && !player.isSpectator()) {
			player.getAbilities().mayfly = false;
			player.getAbilities().flying = false;
			player.onUpdateAbilities();
		}
		player.containerMenu.broadcastChanges();
		return new Pack(parts, items, added, experience, effects, vitals, gameMode, flight);
	}

	/** {@link #restore(ServerPlayer, boolean, Predicate)} keeping nothing of what they carry now. */
	public void restore(ServerPlayer player, boolean replace) {
		restore(player, replace, stack -> false);
	}

	/**
	 * Hand back the parts this pack took. With {@code replace}, what the player carries now in those
	 * parts is cleared first, except what {@code keep} lets out (a prize, a keepsake), which comes back
	 * after their own things; without, what they carry stays and their own things go round it. Each
	 * item goes back to the slot it came from, or wherever there is room where that is taken, or at
	 * their feet. Effects running now are replaced with the saved ones only with {@code replace}.
	 */
	public void restore(ServerPlayer player, boolean replace, Predicate<ItemStack> keep) {
		boolean inventory = has(Part.INVENTORY);
		boolean hands = inventory || has(Part.HANDS);
		boolean addedSlots = has(Part.ADDED_SLOTS);
		// A window open would hand its grid back into the pack being cleared, after it was cleared.
		if (hands && player.containerMenu != player.inventoryMenu) player.closeContainer();
		Inventory pack = player.getInventory();

		List<ItemStack> kept = new ArrayList<>();
		if (replace) {
			if (inventory) {
				for (int slot = 0; slot < pack.getContainerSize(); slot++) keepIf(pack.getItem(slot), keep, kept);
				pack.clearContent();
			}
			if (hands) {
				keepIf(player.inventoryMenu.getCarried(), keep, kept);
				var grid = player.inventoryMenu.getCraftSlots();
				for (int i = 0; i < grid.getContainerSize(); i++) keepIf(grid.getItem(i), keep, kept);
				clearHands(player);
			}
			if (addedSlots) for (Added one : takeAdded(player)) keepIf(one.stack(), keep, kept);
		}

		for (Slot slot : items) {
			ItemStack stack = slot.stack().copy();
			if (stack.isEmpty()) continue;
			if (slot.slot() >= 0 && slot.slot() < pack.getContainerSize() && pack.getItem(slot.slot()).isEmpty()) {
				pack.setItem(slot.slot(), stack);
			} else {
				pack.placeItemBackInInventory(stack, Prediction.SERVER_ONLY);
			}
		}
		if (addedSlots) putBackAdded(player, added);
		for (ItemStack stack : kept) pack.placeItemBackInInventory(stack, Prediction.SERVER_ONLY);

		if (has(Part.XP)) experience.restore(player);
		if (has(Part.EFFECTS)) {
			if (replace) player.removeAllEffects();
			for (MobEffectInstance effect : effects) player.addEffect(new MobEffectInstance(effect));
		}
		// The mode first: a creative player is not let burn, so vitals handed back in the visit's
		// creative would come back with the fire put out.
		if (has(Part.GAME_MODE)) {
			GameType before = savedGameMode();
			if (player.gameMode() != before) player.setGameMode(before);
		}
		if (has(Part.VITALS)) vitals.restore(player);
		if (has(Part.FLIGHT) && !player.gameMode().isCreative() && !player.isSpectator()) {
			player.getAbilities().mayfly = flight.mayFly();
			player.getAbilities().flying = flight.mayFly() && flight.flying();
			player.onUpdateAbilities();
		}
		player.containerMenu.broadcastChanges();
	}

	private static void keepIf(ItemStack stack, Predicate<ItemStack> keep, List<ItemStack> kept) {
		if (!stack.isEmpty() && keep.test(stack)) kept.add(stack.copy());
	}

	private static void clearHands(ServerPlayer player) {
		player.inventoryMenu.setCarried(ItemStack.EMPTY);
		player.inventoryMenu.getCraftSlots().clearContent();
		player.inventoryMenu.slotsChanged(player.inventoryMenu.getCraftSlots());
	}

	private static List<Added> takeAdded(ServerPlayer player) {
		var slots = PandoricalApi.playerInventory();
		List<Added> taken = new ArrayList<>();
		for (var registration : slots.registeredSlots()) {
			for (var entry : registration.slots()) {
				ItemStack stack = slots.getSlot(player, registration.namespace(), entry.slotIndex());
				if (stack.isEmpty()) continue;
				taken.add(new Added(registration.namespace(), entry.slotIndex(), stack.copy()));
				slots.setSlot(player, registration.namespace(), entry.slotIndex(), ItemStack.EMPTY);
			}
		}
		return taken;
	}

	/** Each back in the slot it came from, or into the pack where that slot is gone, taken, or no longer takes it. */
	private static void putBackAdded(ServerPlayer player, List<Added> held) {
		var slots = PandoricalApi.playerInventory();
		for (Added one : held) {
			if (one.stack().isEmpty()) continue;
			boolean fits = slots.registeredSlots().stream()
				.filter(registration -> registration.namespace().equals(one.namespace()))
				.flatMap(registration -> registration.slots().stream())
				.anyMatch(entry -> entry.slotIndex() == one.slot() && entry.validator().test(one.stack()));
			if (fits && slots.getSlot(player, one.namespace(), one.slot()).isEmpty()) {
				slots.setSlot(player, one.namespace(), one.slot(), one.stack().copy());
			} else {
				player.getInventory().placeItemBackInInventory(one.stack().copy(), Prediction.SERVER_ONLY);
			}
		}
	}
}
