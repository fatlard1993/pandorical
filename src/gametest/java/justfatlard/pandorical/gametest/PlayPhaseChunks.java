package justfatlard.pandorical.gametest;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import justfatlard.pandorical.content.ContentRegistry;
import justfatlard.pandorical.protocol.BlockShapeTable;
import justfatlard.pandorical.protocol.ContentChunks;
import justfatlard.pandorical.protocol.SyncContentConfigS2C;
import justfatlard.pandorical.protocol.SyncContentS2C;
import justfatlard.pandorical.protocol.SyncContentV2S2C;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Content far past one payload still reaches a client that falls back to the play-phase sync: every
 * packet the server would send fits under the payload limit, and the client puts them back
 * together into exactly what was sent. Past the limit even packed: the house server's mixed slabs
 * alone are sixty thousand states, and the suite only grows.
 */
public final class PlayPhaseChunks implements FabricClientGameTest {

	@Override
	public void runTest(ClientGameTestContext context) {
		SyncContentS2C whole = houseSized();

		int perState = ProtocolFrozen.encode(SyncContentS2C.STREAM_CODEC, whole).length;
		assertThat(perState > 4 * ContentChunks.PLAY_PAYLOAD_LIMIT,
			"the sample should be well past one payload, not " + perState + " bytes");

		int packedWhole = ProtocolFrozen.encode(SyncContentV2S2C.STREAM_CODEC, new SyncContentV2S2C(new SyncContentConfigS2C(
			whole.blocks(), whole.items(), 0, 1, whole.expectedAssetChunks(), whole.entityTypes(), whole.blockEntityTypes(),
			whole.villagerProfessions(), whole.poiTypes(), whole.menuTypes(), whole.recipeBookCategories(),
			whole.solidRails()))).length;
		assertThat(packedWhole > ContentChunks.PLAY_PAYLOAD_LIMIT,
			"the sample should be past one payload even packed, not " + packedWhole + " bytes");

		List<CustomPacketPayload> packets = ContentRegistry.playPhasePackets(whole, true);
		List<SyncContentConfigS2C> received = new ArrayList<>();
		for (CustomPacketPayload packet : packets) {
			if (!(packet instanceof SyncContentV2S2C chunk)) {
				int size = ProtocolFrozen.encode(SyncContentS2C.STREAM_CODEC, (SyncContentS2C) packet).length;
				throw new AssertionError("the play-phase sync went as one " + packet.type().id() + " payload of "
					+ size + " bytes, over the " + ContentChunks.PLAY_PAYLOAD_LIMIT + " byte limit: the client gets no content");
			}
			byte[] bytes = ProtocolFrozen.encode(SyncContentV2S2C.STREAM_CODEC, chunk);
			assertThat(bytes.length <= ContentChunks.PLAY_PAYLOAD_LIMIT, "chunk " + chunk.content().chunkIndex()
				+ " is " + bytes.length + " bytes, over the " + ContentChunks.PLAY_PAYLOAD_LIMIT + " byte limit");
			received.add(decode(SyncContentV2S2C.STREAM_CODEC, bytes).content());
		}
		assertThat(received.size() > 1, "content past one payload should go in more than one chunk");

		SyncContentS2C joined = ContentChunks.join(received);
		assertThat(joined.blocks().size() == whole.blocks().size(),
			"blocks lost: " + joined.blocks().size() + " of " + whole.blocks().size());
		for (int i = 0; i < whole.blocks().size(); i++) assertSame(whole.blocks().get(i), joined.blocks().get(i));
		assertThat(joined.items().equals(whole.items()), "items changed on the way");
		assertThat(joined.entityTypes().equals(whole.entityTypes())
			&& joined.blockEntityTypes().equals(whole.blockEntityTypes())
			&& joined.villagerProfessions().equals(whole.villagerProfessions())
			&& joined.poiTypes().equals(whole.poiTypes()) && joined.menuTypes().equals(whole.menuTypes())
			&& joined.recipeBookCategories().equals(whole.recipeBookCategories())
			&& joined.expectedAssetChunks() == whole.expectedAssetChunks()
			&& joined.solidRails() == whole.solidRails(), "registry stubs or flags changed on the way");

		// A client too old for the chunks still gets the one payload it reads.
		assertThat(ContentRegistry.playPhasePackets(whole, false).equals(List.of(whole)),
			"an older client should be sent the per-state payload unchanged");
	}

	/** One block of sixty thousand states beside two thousand small ones that share no shapes. */
	private static SyncContentS2C houseSized() {
		List<SyncContentS2C.BlockEntry> blocks = new ArrayList<>();
		int nextState = 30_000;

		BlockShapeTable.Builder slab = new BlockShapeTable.Builder();
		int slabStates = 60_000;
		for (int i = 0; i < slabStates; i++) {
			float lower = (i % 16) / 32F;
			float upper = 0.5F + ((i / 16) % 16) / 32F;
			var shape = new BlockShapeTable.Shape(new float[] {0F, 0F, 0F, 1F, lower, 1F, 0F, 0.5F, 0F, 1F, upper, 1F});
			slab.add(shape, shape);
		}
		blocks.add(entry("mymod:mixed_slab", nextState, slabStates, slab.build()));
		nextState += slabStates;

		// Every one shaped its own way, so even packed there is no sharing to save the size.
		for (int b = 0; b < 2000; b++) {
			BlockShapeTable.Builder own = new BlockShapeTable.Builder();
			for (int i = 0; i < 32; i++) {
				float top = (1 + (b * 32 + i) % 4093) / 4096F;
				var shape = new BlockShapeTable.Shape(new float[] {0.375F, 0F, 0.375F, 0.625F, top, 0.625F});
				own.add(shape, i % 2 == 0 ? shape : BlockShapeTable.Shape.EMPTY);
			}
			blocks.add(entry("mymod:post_" + b, nextState, 32, own.build()));
			nextState += 32;
		}

		List<SyncContentS2C.ItemEntry> items = new ArrayList<>();
		for (int i = 0; i < 3000; i++) {
			items.add(new SyncContentS2C.ItemEntry("mymod:thing_" + i, "mymod:item/thing_" + i, 64, 0, false, "", "", ""));
		}

		return new SyncContentS2C(blocks, items, 3,
			List.of("mymod:shark"), List.of("mymod:crate"), List.of("mymod:weaver"), List.of("mymod:loom"),
			List.of("mymod:press"), List.of("mymod:pressing"), true);
	}

	private static SyncContentS2C.BlockEntry entry(String id, int firstState, int count, BlockShapeTable shapes) {
		List<Integer> ids = new ArrayList<>(count);
		byte[] light = new byte[count];
		for (int i = 0; i < count; i++) {
			ids.add(firstState + i);
			light[i] = (byte) (i % 3 == 0 ? 7 : 0);
		}
		return new SyncContentS2C.BlockEntry(id, "minecraft:smooth_stone_slab", List.of("half:e:bottom,top"),
			"mymod:block/x", ids, shapes, light, false, true, 2.0F, 1);
	}

	private static void assertSame(SyncContentS2C.BlockEntry sent, SyncContentS2C.BlockEntry read) {
		String where = sent.id() + ": ";
		assertThat(sent.id().equals(read.id()) && sent.baseBlockId().equals(read.baseBlockId())
			&& sent.stateProperties().equals(read.stateProperties()) && sent.modelId().equals(read.modelId()),
			where + "names changed");
		assertThat(sent.stateIds().equals(read.stateIds()), where + "state ids changed");
		assertThat(sent.shapes().equals(read.shapes()), where + "shapes changed");
		assertThat(Arrays.equals(sent.lightData(), read.lightData()), where + "light changed");
		assertThat(sent.climbable() == read.climbable() && sent.interactive() == read.interactive()
			&& sent.destroyTime() == read.destroyTime() && sent.requiresCorrectTool() == read.requiresCorrectTool(),
			where + "flags changed");
	}

	private static <T> T decode(StreamCodec<ByteBuf, T> codec, byte[] bytes) {
		ByteBuf buf = Unpooled.wrappedBuffer(bytes);
		T read = codec.decode(buf);
		assertThat(buf.readableBytes() == 0, buf.readableBytes() + " bytes left over after reading a chunk");
		return read;
	}

	private static void assertThat(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}
}
