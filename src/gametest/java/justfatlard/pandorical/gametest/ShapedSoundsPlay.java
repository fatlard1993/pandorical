package justfatlard.pandorical.gametest;

import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.ShapedSound;
import justfatlard.pandorical.client.ambience.ShapedSounds;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundSource;

import java.util.List;

/**
 * A shaped sound played from the server reaches a Pandorical client as one, and starts a voice for
 * the sound and each layer: at the pitch asked, three times up where vanilla stops at two, in the
 * records category, fading out with distance. A player out of range is sent nothing. A client
 * without Pandorical would be sent plain sounds, held to vanilla's range.
 */
public final class ShapedSoundsPlay implements FabricClientGameTest {
	private static final Identifier CHIME = Identifier.withDefaultNamespace("block.amethyst_block.chime");
	private static final Identifier BELL = Identifier.withDefaultNamespace("block.note_block.bell");

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, "pandorical", session -> {
			int before = context.computeOnClient(client -> ShapedSounds.played());
			ShapedSound chime = ShapedSound.of(CHIME).pitch(3.0F).volume(0.8F).treble(0.5F).length(0.4F).release(0.2F)
				.orbit(2.0F, 0.5F).layers(List.of(new ShapedSound.Layer(BELL, 0.5F, 0.5F, 0)));
			session.onServer(server -> PandoricalApi.playShaped(session.player().level(),
				session.player().position().add(3, 0, 0), chime, 32));
			session.waitTicks(5);
			int after = context.computeOnClient(client -> ShapedSounds.played());
			if (after != before + 2) throw new AssertionError("a shaped sound with one layer started " + (after - before) + " voices, not 2");
			List<SoundInstance> recent = context.computeOnClient(client -> ShapedSounds.recent());
			SoundInstance first = recent.get(recent.size() - 2), layer = recent.get(recent.size() - 1);
			if (!first.getIdentifier().equals(CHIME) || !layer.getIdentifier().equals(BELL)) {
				throw new AssertionError("the shaped voices played " + first.getIdentifier() + " and " + layer.getIdentifier());
			}
			if (first.getSource() != SoundSource.RECORDS) throw new AssertionError("a shaped sound played in " + first.getSource() + ", not the records category");
			if (Math.abs(first.getPitch() - 3.0F) > 0.001F) throw new AssertionError("a shaped sound asked three times up played at " + first.getPitch());
			if (Math.abs(layer.getPitch() - 1.5F) > 0.001F) throw new AssertionError("a layer at half the voice's pitch of 3 played at " + layer.getPitch());

			// Out of range: nothing is sent at all
			session.onServer(server -> PandoricalApi.playShaped(session.player().level(),
				session.player().position().add(60, 0, 0), chime, 32));
			session.waitTicks(5);
			if (context.computeOnClient(client -> ShapedSounds.played()) != after) throw new AssertionError("a player 60 blocks off a shaped sound heard 32 blocks round got it");

			plainLayersKeepTheirTiming(session);

			if (ShapedSound.vanillaPitch(3.0F) != 2.0F || ShapedSound.vanillaPitch(0.2F) != 0.5F) throw new AssertionError("a vanilla client's pitch is not held to half and double");
			if (ShapedSound.vanillaVolume(0.5F, 64) != 2.0F || ShapedSound.vanillaVolume(0.5F, 8) != 0.5F) throw new AssertionError("a vanilla client's volume does not carry a sound its range");
		});
	}

	/**
	 * A game that cannot take a shaped sound, vanilla or a Pandorical from before them, is sent the
	 * voice and each layer plainly: a layer with no delay at once, a delayed one held back by the
	 * server for its delay, never every layer at once.
	 */
	private static void plainLayersKeepTheirTiming(Smoke.Session session) {
		List<long[]> sent = java.util.Collections.synchronizedList(new java.util.ArrayList<>());
		List<Identifier> what = java.util.Collections.synchronizedList(new java.util.ArrayList<>());
		ShapedSound pop = ShapedSound.of(CHIME).layers(List.of(
			new ShapedSound.Layer(BELL, 0.5F, 1.0F, 0),
			new ShapedSound.Layer(BELL, 0.5F, 1.0F, 6)));
		long[] start = new long[1];
		session.onServer(server -> {
			justfatlard.pandorical.push.ShapedSounds.watch((to, packet) -> {
				if (to != session.player()) return;
				sent.add(new long[] {server.getTickCount()});
				what.add(packet.getSound().value().location());
			});
			start[0] = server.getTickCount();
			justfatlard.pandorical.push.ShapedSounds.plainly(session.player(), session.player().position(), pop, 16);
		});
		session.waitTicks(12);
		session.onServer(server -> justfatlard.pandorical.push.ShapedSounds.watch(null));
		if (sent.size() != 3) throw new AssertionError("a plain voice with two layers sent " + sent.size() + " sounds, not 3");
		long first = sent.get(0)[0] - start[0], second = sent.get(1)[0] - start[0], third = sent.get(2)[0] - start[0];
		if (first != 0 || second != 0) throw new AssertionError("the voice and its undelayed layer went " + first + " and " + second + " ticks late, not at once");
		if (third < 5 || third > 7) throw new AssertionError("a layer six ticks behind went " + third + " ticks after the voice");
		if (!what.get(0).equals(CHIME) || !what.get(2).equals(BELL)) throw new AssertionError("the plain sounds went in the order " + what);
	}
}
