package justfatlard.pandorical.gametest;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.client.content.StandInSounds;
import justfatlard.pandorical.content.ContentRegistry;
import justfatlard.pandorical.protocol.BlockSoundsConfigS2C;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.sounds.BlockSoundSet;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * A stand-in sounds of the block it stands in for, not of the base it was built from.
 *
 * <p>A client lacking a server's block builds it from the base block's settings, sound set
 * included, and plays its own player's steps, hits and breaks from that, while everyone else hears
 * the real block from the server. So the server sends the real sets where they differ from the
 * base's, state by state, and the stand-in's states answer with them. This checks the table the
 * server builds (one sound per state, as a mixed slab's top half decides), that it travels, that a
 * block dressed in it answers every lookup with it and gives its own back after, and that a block
 * synced unregistered is given a base of its own sound.
 */
public final class StandInsSoundTrue implements FabricClientGameTest {

	@Override
	public void runTest(ClientGameTestContext context) {
		ContentRegistry registry = PandoricalApi.contentRegistry();

		// The server's table: oak planks would sound of wood; the block is copper hard, wool soft.
		Block muffled = BuiltInRegistries.BLOCK.getValue(Identifier.parse(GateContent.MUFFLED_ID));
		BlockSoundsConfigS2C.Entry sent = null;
		for (var entry : registry.buildBlockSounds()) {
			if (entry.block().equals(GateContent.MUFFLED_ID)) sent = entry;
			if (entry.block().equals(GateContent.BLOCK_ID)) {
				throw new AssertionError("a block sounding of its base should not be sent its sounds: " + entry);
			}
		}
		if (sent == null) throw new AssertionError("a block that sounds unlike its base was not sent its sounds");
		List<BlockState> states = muffled.getStateDefinition().getPossibleStates();
		List<Optional<ResourceKey<BlockSoundSet>>> played = registry.standInSounds(GateContent.MUFFLED_ID);
		if (played.size() != states.size()) {
			throw new AssertionError("stand-in sounds cover " + played.size() + " states, not " + states.size());
		}
		for (int i = 0; i < states.size(); i++) {
			var heard = states.get(i).getSounds();
			if (!heard.equals(played.get(i))) {
				throw new AssertionError(states.get(i) + " sounds " + heard + " but its stand-in " + played.get(i));
			}
		}

		// On the wire.
		ByteBuf buf = Unpooled.buffer();
		BlockSoundsConfigS2C.STREAM_CODEC.encode(buf, new BlockSoundsConfigS2C(List.of(sent)));
		BlockSoundsConfigS2C read = BlockSoundsConfigS2C.STREAM_CODEC.decode(buf);
		if (buf.isReadable() || !read.blocks().equals(List.of(sent))) {
			throw new AssertionError("the sound table changed on the wire: " + sent + " read as " + read.blocks());
		}

		// Worn: an oak slab, two halves of its states dressed as copper and wool, as a stand-in is.
		Block slab = Blocks.OAK_SLAB;
		List<BlockState> slabStates = slab.getStateDefinition().getPossibleStates();
		List<Integer> perState = new ArrayList<>();
		for (int i = 0; i < slabStates.size(); i++) perState.add(i % 2);
		var dress = new BlockSoundsConfigS2C.Entry("minecraft:oak_slab",
			List.of(BlockSoundSets.COPPER.identifier().toString(), BlockSoundSets.WOOL.identifier().toString()), perState);
		try {
			StandInSounds.wear(slab, dress);
			for (int i = 0; i < slabStates.size(); i++) {
				var want = i % 2 == 0 ? BlockSoundSets.COPPER : BlockSoundSets.WOOL;
				var got = slabStates.get(i).getSounds();
				if (!got.equals(Optional.of(want))) {
					throw new AssertionError(slabStates.get(i) + " dressed as " + want + " still sounds " + got);
				}
			}
			if (!Blocks.STONE.defaultBlockState().getSounds().equals(Optional.of(BlockSoundSets.STONE))) {
				throw new AssertionError("dressing one block changed another's sound");
			}
		} finally {
			StandInSounds.undress(slab);
		}
		if (!slab.defaultBlockState().getSounds().equals(Optional.of(BlockSoundSets.WOOD))) {
			throw new AssertionError("an undressed block should sound of itself again, not "
				+ slab.defaultBlockState().getSounds());
		}

		// A block synced unregistered stands in as a vanilla block of its own sound.
		List<String> wrong = new ArrayList<>();
		for (var named : ContentRegistry.namedBasesBySound().entrySet()) {
			Block base = BuiltInRegistries.BLOCK.getOptional(Identifier.parse(named.getValue())).orElse(null);
			if (base == null) {
				wrong.add(named.getValue() + " (no such block)");
			} else if (!base.defaultBlockState().getSounds().equals(Optional.of(named.getKey()))) {
				wrong.add(named.getValue() + " sounds " + base.defaultBlockState().getSounds() + ", not " + named.getKey());
			}
		}
		java.util.Set<ResourceKey<BlockSoundSet>> seen = new java.util.HashSet<>();
		for (Block block : BuiltInRegistries.BLOCK) {
			var sound = block.defaultBlockState().getSounds().orElse(null);
			if (sound == null || !seen.add(sound)) continue;
			String inferred = ContentRegistry.inferBaseBlockFromSound(sound);
			var base = BuiltInRegistries.BLOCK.getValue(Identifier.parse(inferred));
			if (!base.defaultBlockState().getSounds().equals(Optional.of(sound))) {
				wrong.add(sound.identifier() + " is inferred as " + inferred);
			}
		}
		if (!wrong.isEmpty()) throw new AssertionError("inferred bases unlike their sound: " + wrong);
	}
}
