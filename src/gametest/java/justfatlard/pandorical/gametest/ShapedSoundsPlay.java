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

			if (ShapedSound.vanillaPitch(3.0F) != 2.0F || ShapedSound.vanillaPitch(0.2F) != 0.5F) throw new AssertionError("a vanilla client's pitch is not held to half and double");
			if (ShapedSound.vanillaVolume(0.5F, 64) != 2.0F || ShapedSound.vanillaVolume(0.5F, 8) != 0.5F) throw new AssertionError("a vanilla client's volume does not carry a sound its range");
		});
	}
}
