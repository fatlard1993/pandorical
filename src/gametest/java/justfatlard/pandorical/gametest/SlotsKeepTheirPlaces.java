package justfatlard.pandorical.gametest;

import justfatlard.pandorical.Pandorical;
import justfatlard.pandorical.api.PlayerInventoryApiImpl;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;
import java.util.Map;

/**
 * What a mod added to the inventory held is saved slot by slot: an item whose own mod is missing
 * waits in its slot, the others stay in theirs, and it is itself again when that mod is back.
 */
public final class SlotsKeepTheirPlaces implements FabricClientGameTest {
	private static final String SAVED = "{\"some-mod:worn\":[{count:1,id:\"gone-mod:hat\"},{},{count:3,id:\"minecraft:diamond\"}]}";

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, Pandorical.MOD_ID, session -> session.onServer(server -> {
			var codec = PlayerInventoryApiImpl.EXTRA_SLOTS.persistenceCodec();
			var ops = server.registryAccess().createSerializationContext(NbtOps.INSTANCE);
			CompoundTag saved = parse(SAVED);
			List<ItemStack> held = codec.parse(ops, saved).resultOrPartial().map(Map::values).orElseThrow().iterator().next();
			if (held.size() != 3 || !held.get(1).isEmpty() || !held.get(2).is(Items.DIAMOND) || held.get(2).getCount() != 3) {
				throw new AssertionError("with the first item's mod missing, the slots hold " + held);
			}
			Tag again = codec.encodeStart(ops, Map.of("some-mod:worn", held.stream().map(ItemStack::copy).toList())).getOrThrow();
			if (!again.equals(saved)) throw new AssertionError("saved again as " + again + " and not " + saved);
			List<ItemStack> back = codec.parse(ops, parse(again.toString().replace("gone-mod:hat", "minecraft:leather_helmet"))).getOrThrow().get("some-mod:worn");
			if (!back.getFirst().is(Items.LEATHER_HELMET)) throw new AssertionError("with its mod back, the first slot holds " + back);
		}));
	}

	private static CompoundTag parse(String text) {
		try {
			return TagParser.parseCompoundFully(text);
		} catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
			throw new AssertionError(e);
		}
	}
}
