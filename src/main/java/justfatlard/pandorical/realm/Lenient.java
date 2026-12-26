package justfatlard.pandorical.realm;

import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.DynamicOps;
import justfatlard.pandorical.Pandorical;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Saved things that must survive a missing mod: one item this server cannot read never takes a
 * whole stash with it.
 */
public final class Lenient {
	private Lenient() {}

	/** Where a stand-in keeps the item it stands for, as saved. */
	public static final String RAW = "pandorical_missing_item";
	/** Learning Blocks' key for the same, read so its stand-ins keep coming back as they were. */
	private static final String LEARNING_RAW = "learning_missing_item";

	/**
	 * An item that will not decode becomes a piece of paper named "Missing item: id", carrying what
	 * was saved, untouched; saved again, it is written back exactly as it was.
	 */
	public static final Codec<ItemStack> ITEM = new Codec<>() {
		@Override
		public <T> DataResult<Pair<ItemStack, T>> decode(DynamicOps<T> ops, T input) {
			DataResult<Pair<ItemStack, T>> read;
			try {
				read = ItemStack.CODEC.decode(ops, input);
			} catch (RuntimeException e) {
				read = DataResult.error(() -> String.valueOf(e));
			}
			if (read.isSuccess()) return read;
			Tag raw = new Dynamic<>(ops, input).convert(NbtOps.INSTANCE).getValue();
			String id = raw instanceof CompoundTag compound ? compound.getStringOr("id", "?") : "?";
			Pandorical.LOGGER.warn("A saved item could not be read ({}); kept as a stand-in until it can be: {}",
				read.error().map(error -> error.message()).orElse("unknown"), raw);
			return DataResult.success(Pair.of(standIn(id, raw), ops.empty()));
		}

		@Override
		public <T> DataResult<T> encode(ItemStack stack, DynamicOps<T> ops, T prefix) {
			Tag raw = rawOf(stack);
			if (raw != null) return DataResult.success(NbtOps.INSTANCE.convertTo(ops, raw));
			return ItemStack.CODEC.encode(stack, ops, prefix);
		}
	};

	/** The same for a slot that may be empty, so each keeps its place in a list. */
	public static final Codec<ItemStack> OPTIONAL_ITEM = ExtraCodecs.optionalEmptyMap(ITEM)
		.xmap(stack -> stack.orElse(ItemStack.EMPTY), stack -> stack.isEmpty() ? Optional.empty() : Optional.of(stack));

	public static ItemStack standIn(String id, Tag raw) {
		ItemStack paper = new ItemStack(Items.PAPER);
		paper.set(DataComponents.CUSTOM_NAME, Component.literal("Missing item: " + id));
		CompoundTag data = new CompoundTag();
		data.put(RAW, raw.copy());
		paper.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
		return paper;
	}

	/** The item a stand-in holds, as saved, or null for any other item. */
	public static @Nullable Tag rawOf(ItemStack stack) {
		if (!stack.is(Items.PAPER)) return null;
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		if (data == null) return null;
		CompoundTag tag = data.copyTag();
		if (tag.contains(RAW)) return tag.get(RAW);
		if (tag.contains(LEARNING_RAW)) return tag.get(LEARNING_RAW);
		return null;
	}

	/** A list where an entry that will not read is left out with a warning, rather than taking the list with it. */
	public static <A> Codec<List<A>> dropping(Codec<A> element, String what) {
		Codec<List<A>> strict = element.listOf();
		return new Codec<>() {
			@Override
			public <T> DataResult<Pair<List<A>, T>> decode(DynamicOps<T> ops, T input) {
				return ops.getStream(input).map(entries -> {
					List<A> read = new ArrayList<>();
					entries.forEach(entry -> element.parse(ops, entry).ifSuccess(read::add).ifError(error ->
						Pandorical.LOGGER.warn("{} could not be read and is left out ({}): {}", what, error.message(), entry)));
					return Pair.of(read, ops.empty());
				});
			}

			@Override
			public <T> DataResult<T> encode(List<A> values, DynamicOps<T> ops, T prefix) {
				return strict.encode(values, ops, prefix);
			}
		};
	}
}
