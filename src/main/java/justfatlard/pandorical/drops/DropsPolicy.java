package justfatlard.pandorical.drops;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import justfatlard.pandorical.api.DropsApi;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.Mth;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/** Which of the drops fixes are on, for the mixins to read live. See {@link DropsApi}. */
public final class DropsPolicy implements DropsApi {
	public static final DropsPolicy INSTANCE = new DropsPolicy();

	private DropsPolicy() {}

	/** Vanilla's merge reach, in tenths of a block; at or below it the wider reach is off. */
	public static final int VANILLA_MERGE_TENTHS = 5;
	public static final int MOST_MERGE_TENTHS = 160;
	/** Vanilla's tracking range for items and orbs, 6 chunks. */
	public static final int MOST_TRACKING_BLOCKS = 96;

	/** Items that never merge with another stack, ours and Get It Together, Drops!'s name for it. */
	public static final List<TagKey<Item>> NEVER_MERGE = List.of(
		TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("pandorical", "drops_never_merge")),
		TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("getittogetherdrops", "do_not_combine")));
	/** Items that merge only as close as vanilla merges them, whatever the reach. */
	public static final List<TagKey<Item>> MERGE_AS_VANILLA = List.of(
		TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("pandorical", "drops_merge_as_vanilla")),
		TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("getittogetherdrops", "ignore")));

	public static boolean in(ItemStack stack, List<TagKey<Item>> tags) {
		for (TagKey<Item> tag : tags) {
			if (stack.is(tag)) return true;
		}
		return false;
	}

	/** Never merges: in the tag, or on the op's list. */
	public static boolean neverMerges(MinecraftServer server, ItemStack stack) {
		return in(stack, NEVER_MERGE) || Listed.of(Choices.get(server).never).matches(stack);
	}

	/**
	 * Merges only as close as vanilla: in the tag, or, when the op has listed what may merge from
	 * afar, not on that list.
	 */
	public static boolean mergesAsVanilla(MinecraftServer server, ItemStack stack) {
		if (in(stack, MERGE_AS_VANILLA)) return true;
		List<String> afar = Choices.get(server).afar;
		return !afar.isEmpty() && !Listed.of(afar).matches(stack);
	}

	/** Item ids and #tags as an op typed them, parsed once per change of the list. */
	private record Listed(List<String> source, java.util.Set<Identifier> items, List<TagKey<Item>> tags) {
		private static volatile Listed last;

		static Listed of(List<String> source) {
			Listed cached = last;
			if (cached != null && cached.source == source) return cached;
			java.util.Set<Identifier> items = new java.util.HashSet<>();
			List<TagKey<Item>> tags = new java.util.ArrayList<>();
			for (String entry : source) {
				Identifier id = Identifier.tryParse(entry.startsWith("#") ? entry.substring(1) : entry);
				if (id == null) continue;
				if (entry.startsWith("#")) tags.add(TagKey.create(Registries.ITEM, id));
				else items.add(id);
			}
			Listed made = new Listed(source, items, tags);
			last = made;
			return made;
		}

		boolean matches(ItemStack stack) {
			if (source.isEmpty()) return false;
			if (items.contains(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()))) return true;
			return in(stack, tags);
		}
	}

	/** Why an entry for an item list will not do, or null: an item id, or a tag after #. */
	public static String listProblem(List<String> entries) {
		for (String entry : entries) {
			if (Identifier.tryParse(entry.startsWith("#") ? entry.substring(1) : entry) == null) {
				return entry + " is not an item id or a #tag";
			}
		}
		return null;
	}

	private static volatile boolean clumpByDefault = false;
	private static volatile int mergeTenthsByDefault = VANILLA_MERGE_TENTHS;
	private static volatile int trackingByDefault = 0;

	@Override
	public void clumpExperience(boolean byDefault) {
		clumpByDefault = byDefault;
	}

	@Override
	public void itemMergeRadius(double blocks) {
		mergeTenthsByDefault = mergeTenths((int) Math.round(blocks * 10));
	}

	@Override
	public void itemTrackingRange(int blocks) {
		trackingByDefault = trackingBlocks(blocks);
	}

	public static boolean clumping(MinecraftServer server) {
		Boolean chosen = Choices.get(server).clump;
		return chosen != null ? chosen : clumpByDefault;
	}

	/** In tenths of a block; {@link #VANILLA_MERGE_TENTHS} when the wider reach is off. */
	public static int mergeRadius(MinecraftServer server) {
		Integer chosen = Choices.get(server).mergeTenths;
		return chosen != null ? chosen : mergeTenthsByDefault;
	}

	public static boolean widerMerge(MinecraftServer server) {
		return mergeRadius(server) > VANILLA_MERGE_TENTHS || verticalTenths(server) > 0;
	}

	/** How far above and below stacks look for others to merge with, in tenths; 0 is level only, as vanilla. */
	public static int verticalTenths(MinecraftServer server) {
		Integer chosen = Choices.get(server).verticalTenths;
		return chosen != null ? chosen : 0;
	}

	public static void chooseVerticalTenths(MinecraftServer server, int tenths) {
		Choices choices = Choices.get(server);
		choices.verticalTenths = Mth.clamp(tenths, 0, MOST_MERGE_TENTHS);
		choices.setDirty();
	}

	public static List<String> neverList(MinecraftServer server) {
		return Choices.get(server).never;
	}

	public static void chooseNeverList(MinecraftServer server, List<String> entries) {
		Choices choices = Choices.get(server);
		choices.never = List.copyOf(entries);
		choices.setDirty();
	}

	public static List<String> afarList(MinecraftServer server) {
		return Choices.get(server).afar;
	}

	public static void chooseAfarList(MinecraftServer server, List<String> entries) {
		Choices choices = Choices.get(server);
		choices.afar = List.copyOf(entries);
		choices.setDirty();
	}

	/** Whether a dropped stack merges the moment it lands in the world, rather than on its next look round. */
	public static boolean mergeOnDrop(MinecraftServer server) {
		return Boolean.TRUE.equals(Choices.get(server).onDrop);
	}

	public static void chooseMergeOnDrop(MinecraftServer server, boolean on) {
		Choices choices = Choices.get(server);
		choices.onDrop = on;
		choices.setDirty();
	}

	/**
	 * A server moving over from Drop Stacker keeps how far its stacks merged and what it kept apart:
	 * its config is read once into the world's choices, where an op has not chosen. Its piles past
	 * a stack, and their labels, are not kept; {@code ItemEntityDropStackerMixin} splits the saved
	 * ones back into stacks.
	 */
	public static void takeDropStackerSettings(MinecraftServer server) {
		if (server.overworld() == null) return;
		Choices choices = Choices.get(server);
		if (Boolean.TRUE.equals(choices.tookDropStacker)) return;
		Path file = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("drop-stacker.json");
		if (!Files.exists(file)) return;
		try (java.io.Reader reader = Files.newBufferedReader(file)) {
			com.google.gson.JsonObject json = com.google.gson.JsonParser.parseReader(reader).getAsJsonObject();
			if (!json.has("enabled") || json.get("enabled").getAsBoolean()) {
				if (json.has("radius") && choices.mergeTenths == null) {
					choices.mergeTenths = mergeTenths((int) Math.round(json.get("radius").getAsDouble() * 10));
				}
				if (json.has("verticalRadius") && choices.verticalTenths == null) {
					choices.verticalTenths = Mth.clamp((int) Math.round(json.get("verticalRadius").getAsDouble() * 10), 0, MOST_MERGE_TENTHS);
				}
				if (json.has("mergeOnSpawn") && choices.onDrop == null) choices.onDrop = json.get("mergeOnSpawn").getAsBoolean();
				if (json.has("blacklist") && choices.never.isEmpty()) choices.never = strings(json.get("blacklist"));
				if (json.has("whitelist") && choices.afar.isEmpty()) choices.afar = strings(json.get("whitelist"));
			}
			justfatlard.pandorical.Pandorical.LOGGER.info("[pandorical] item merging took Drop Stacker's settings from {}", file.getFileName());
		} catch (IOException | RuntimeException e) {
			justfatlard.pandorical.Pandorical.LOGGER.warn("[pandorical] could not read {}; item merging keeps its own settings", file.getFileName(), e);
		}
		choices.tookDropStacker = true;
		choices.setDirty();
	}

	private static List<String> strings(com.google.gson.JsonElement array) {
		List<String> out = new java.util.ArrayList<>();
		if (array.isJsonArray()) {
			for (com.google.gson.JsonElement entry : array.getAsJsonArray()) {
				if (entry.isJsonPrimitive()) out.add(entry.getAsString().trim());
			}
		}
		return List.copyOf(out);
	}

	/**
	 * A server moving over from Get It Together, Drops! keeps how far its stacks merged: the world's
	 * copy of that mod's config is read once into the world's choices, where an op has not chosen.
	 */
	public static void takeGetItTogetherSettings(MinecraftServer server) {
		if (server.overworld() == null) return;
		Choices choices = Choices.get(server);
		if (Boolean.TRUE.equals(choices.taken)) return;
		Path file = server.getWorldPath(LevelResource.ROOT).resolve("serverconfig").resolve("getittogetherdrops-server.toml");
		if (!Files.exists(file)) return;
		try {
			boolean upAndDown = false;
			for (String line : Files.readAllLines(file)) {
				String[] parts = line.split("=", 2);
				if (parts.length != 2) continue;
				String key = parts[0].trim();
				String value = parts[1].trim();
				if (key.equals("radius") && choices.mergeTenths == null) {
					choices.mergeTenths = mergeTenths((int) Math.round(Double.parseDouble(value) * 10));
				} else if (key.equals("checkY")) {
					upAndDown = Boolean.parseBoolean(value);
				}
			}
			// Get It Together looked up and down as far as across.
			if (upAndDown && choices.verticalTenths == null) choices.verticalTenths = mergeRadius(server);
			justfatlard.pandorical.Pandorical.LOGGER.info("[pandorical] item merging took Get It Together, Drops!'s settings from {}", file.getFileName());
		} catch (IOException | RuntimeException e) {
			justfatlard.pandorical.Pandorical.LOGGER.warn("[pandorical] could not read {}; item merging keeps its own settings", file.getFileName(), e);
		}
		choices.taken = true;
		choices.setDirty();
	}

	/** In blocks; 0 leaves vanilla's range. */
	public static int trackingRange(MinecraftServer server) {
		Integer chosen = Choices.get(server).trackingBlocks;
		return chosen != null ? chosen : trackingByDefault;
	}

	/** An op's choice, which from now on is the answer whatever any mod asked for. */
	public static void chooseClumping(MinecraftServer server, boolean on) {
		Choices choices = Choices.get(server);
		choices.clump = on;
		choices.setDirty();
	}

	public static void chooseMergeRadius(MinecraftServer server, int tenths) {
		Choices choices = Choices.get(server);
		choices.mergeTenths = mergeTenths(tenths);
		choices.setDirty();
	}

	public static void chooseTrackingRange(MinecraftServer server, int blocks) {
		Choices choices = Choices.get(server);
		choices.trackingBlocks = trackingBlocks(blocks);
		choices.setDirty();
	}

	private static int mergeTenths(int tenths) {
		return Mth.clamp(tenths, VANILLA_MERGE_TENTHS, MOST_MERGE_TENTHS);
	}

	private static int trackingBlocks(int blocks) {
		return Mth.clamp(blocks, 0, MOST_TRACKING_BLOCKS);
	}

	/** An op's choices about drops, kept with the world. Each is null until an op has chosen. */
	static final class Choices extends SavedData {
		private record Stored(Optional<Boolean> clump, Optional<Integer> mergeTenths, Optional<Integer> trackingBlocks,
				Optional<Integer> verticalTenths, Optional<Boolean> taken, List<String> never, List<String> afar,
				Optional<Boolean> onDrop, Optional<Boolean> tookDropStacker) {
			static final Codec<Stored> CODEC = RecordCodecBuilder.create(instance -> instance.group(
				Codec.BOOL.optionalFieldOf("clump_experience").forGetter(Stored::clump),
				Codec.INT.optionalFieldOf("item_merge_tenths").forGetter(Stored::mergeTenths),
				Codec.INT.optionalFieldOf("item_tracking_blocks").forGetter(Stored::trackingBlocks),
				Codec.INT.optionalFieldOf("item_merge_vertical_tenths").forGetter(Stored::verticalTenths),
				Codec.BOOL.optionalFieldOf("took_get_it_together").forGetter(Stored::taken),
				Codec.STRING.listOf().optionalFieldOf("items_never_merge", List.of()).forGetter(Stored::never),
				Codec.STRING.listOf().optionalFieldOf("items_merge_from_afar", List.of()).forGetter(Stored::afar),
				Codec.BOOL.optionalFieldOf("merge_on_drop").forGetter(Stored::onDrop),
				Codec.BOOL.optionalFieldOf("took_drop_stacker").forGetter(Stored::tookDropStacker)
			).apply(instance, Stored::new));
		}

		static final Codec<Choices> CODEC = Stored.CODEC.xmap(Choices::fromStored, Choices::toStored);

		private static final SavedDataType<Choices> TYPE = new SavedDataType<>(
			Identifier.fromNamespaceAndPath("pandorical", "drops"), Choices::new, CODEC, DataFixTypes.LEVEL);

		Boolean clump;
		Integer mergeTenths;
		Integer trackingBlocks;
		Integer verticalTenths;
		Boolean taken;
		List<String> never = List.of();
		List<String> afar = List.of();
		Boolean onDrop;
		Boolean tookDropStacker;

		/** The running server's, held weakly: asked for every dropped item and orb, every tick. */
		private record Held(java.lang.ref.WeakReference<MinecraftServer> server, Choices choices) {}

		private static volatile Held held;

		static Choices get(MinecraftServer server) {
			Held now = held;
			if (now != null && now.server().get() == server) return now.choices();
			Choices choices = server.overworld().getDataStorage().computeIfAbsent(TYPE);
			held = new Held(new java.lang.ref.WeakReference<>(server), choices);
			return choices;
		}

		private static Choices fromStored(Stored stored) {
			Choices choices = new Choices();
			choices.clump = stored.clump().orElse(null);
			choices.mergeTenths = stored.mergeTenths().orElse(null);
			choices.trackingBlocks = stored.trackingBlocks().orElse(null);
			choices.verticalTenths = stored.verticalTenths().orElse(null);
			choices.taken = stored.taken().orElse(null);
			choices.never = List.copyOf(stored.never());
			choices.afar = List.copyOf(stored.afar());
			choices.onDrop = stored.onDrop().orElse(null);
			choices.tookDropStacker = stored.tookDropStacker().orElse(null);
			return choices;
		}

		private Stored toStored() {
			return new Stored(Optional.ofNullable(clump), Optional.ofNullable(mergeTenths), Optional.ofNullable(trackingBlocks),
				Optional.ofNullable(verticalTenths), Optional.ofNullable(taken), never, afar,
				Optional.ofNullable(onDrop), Optional.ofNullable(tookDropStacker));
		}
	}
}
