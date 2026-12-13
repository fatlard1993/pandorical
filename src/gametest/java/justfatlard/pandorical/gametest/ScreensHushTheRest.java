package justfatlard.pandorical.gametest;

import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.ScreenBuilder;
import justfatlard.pandorical.api.ShapedSound;
import justfatlard.pandorical.client.ambience.AmbienceSound;
import justfatlard.pandorical.client.ambience.ShapedSounds;
import justfatlard.pandorical.client.mixin.ChannelAccessor;
import justfatlard.pandorical.client.screen.PandoricalScreen;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.ChannelAccess;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import org.lwjgl.openal.AL10;

import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * A screen built with {@code hushOtherSounds()} silences every other sound while it is open: an
 * ambient loop already playing, a block loop begun under it, and a shaped sound played to everyone
 * near. A shaped sound played to this player alone is still heard. Everything comes back as it was
 * when the screen goes, closed from the client, replaced by another screen, or closed by the server.
 *
 * <p>Read from the gain OpenAL was given for each sound's channel, so what is checked is what would
 * reach the speakers.
 */
public final class ScreensHushTheRest implements FabricClientGameTest {
	private static final String TYPE = "pandorical-gametest:hush";
	private static final Identifier LOOP = Identifier.withDefaultNamespace("ambient.underwater.loop");
	private static final Identifier BLOCK_LOOP = Identifier.withDefaultNamespace("block.beacon.ambient");
	private static final Identifier SONG = Identifier.withDefaultNamespace("music_disc.cat");

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, "pandorical", session -> {
			SoundInstance ambient = loop(LOOP, SoundSource.AMBIENT);
			context.runOnClient(client -> client.getSoundManager().play(ambient));
			session.waitTicks(5);
			float before = gain(session, ambient);
			if (!(before > 0.0F)) throw new AssertionError("the ambient loop never played (gain " + before + "), so nothing here can be heard to hush");

			String first = open(session, true);
			float hushed = gain(session, ambient);
			if (hushed != 0.0F) throw new AssertionError("an ambient loop kept gain " + hushed + " (of " + before + ") under a screen asking to hush other sounds");

			SoundInstance block = loop(BLOCK_LOOP, SoundSource.BLOCKS);
			context.runOnClient(client -> client.getSoundManager().play(block));
			session.waitTicks(5);
			float blockHushed = gain(session, block);
			if (Float.isNaN(blockHushed)) throw new AssertionError("a block loop begun under the hush was never started, so it cannot come back when the screen closes");
			if (blockHushed != 0.0F) throw new AssertionError("a block loop begun under the hush played at gain " + blockHushed);

			SoundInstance toMe = shaped(session, true);
			float toMeGain = gain(session, toMe);
			if (!(toMeGain > 0.0F)) throw new AssertionError("a shaped sound played to this player alone was hushed by its own screen (gain " + toMeGain + ")");
			SoundInstance toAll = shaped(session, false);
			float toAllGain = gain(session, toAll);
			if (toAllGain != 0.0F) throw new AssertionError("a shaped sound played to everyone near kept gain " + toAllGain + " under the hush");

			// Closed from the client, as Escape does
			context.runOnClient(client -> client.gui.screen().onClose());
			session.waitTicks(3);
			expectBack(session, ambient, before, "the screen was closed from the client");
			float blockBack = gain(session, block);
			if (!(blockBack > 0.0F)) throw new AssertionError("a block loop begun under the hush stayed at gain " + blockBack + " after the screen closed");
			float toAllBack = gain(session, toAll);
			if (!(toAllBack > 0.0F)) throw new AssertionError("a shaped sound played to everyone near stayed at gain " + toAllBack + " after the screen closed");

			// Replaced by a screen that does not hush
			open(session, true);
			if (gain(session, ambient) != 0.0F) throw new AssertionError("a second hushing screen did not hush");
			open(session, false);
			expectBack(session, ambient, before, "a screen that does not hush replaced it");

			// Closed by the server
			String last = open(session, true);
			if (gain(session, ambient) != 0.0F) throw new AssertionError("a third hushing screen did not hush");
			session.onServer(server -> PandoricalApi.screens().close(session.player(), last));
			session.waitTicks(5);
			expectBack(session, ambient, before, "the server closed it");

			context.runOnClient(client -> {
				client.getSoundManager().stop(ambient);
				client.getSoundManager().stop(block);
				client.getSoundManager().stop(toMe);
				client.getSoundManager().stop(toAll);
				client.gui.setScreen(null);
			});
		});
	}

	private static SoundInstance loop(Identifier sound, SoundSource source) {
		return new SimpleSoundInstance(sound, source, 1.0F, 1.0F, RandomSource.create(), true, 0,
			SoundInstance.Attenuation.NONE, 0, 0, 0, true);
	}

	/** Opens a screen from the server and waits for the client to show it; returns its id. */
	private static String open(Smoke.Session session, boolean hush) {
		ScreenBuilder screen = new ScreenBuilder(TYPE).size(120, 60).title(hush ? "Hushed" : "Not hushed");
		if (hush) screen.hushOtherSounds();
		screen.text("line", 8, 8, hush ? "Listen." : "Carry on.");
		String id = screen.screenId();
		session.onServer(server -> PandoricalApi.screens().open(session.player(), screen.build()));
		for (int i = 0; i < 40; i++) {
			session.waitTicks(1);
			boolean shown = session.context().computeOnClient(client ->
				client.gui.screen() instanceof PandoricalScreen ps && ps.getScreenId().equals(id));
			if (shown) break;
		}
		session.waitTicks(3);
		return id;
	}

	/** A long song from the server at this player's ear, to them alone or to everyone near; returns its voice. */
	private static SoundInstance shaped(Smoke.Session session, boolean toMe) {
		int before = session.context().computeOnClient(client -> ShapedSounds.played());
		session.onServer(server -> {
			var at = session.player().getEyePosition();
			if (toMe) PandoricalApi.playShapedTo(session.player(), at, ShapedSound.of(SONG), 16);
			else PandoricalApi.playShaped(session.player().level(), at, ShapedSound.of(SONG), 16);
		});
		for (int i = 0; i < 40 && session.context().computeOnClient(client -> ShapedSounds.played()) == before; i++) session.waitTicks(1);
		session.waitTicks(5);
		SoundInstance voice = session.context().computeOnClient(client -> ShapedSounds.last());
		if (!(voice instanceof AmbienceSound.Voice v)) throw new AssertionError("no shaped voice started");
		if (v.addressed() != toMe) throw new AssertionError("a shaped sound played " + (toMe ? "to one player" : "to everyone near")
			+ " was taken as " + (v.addressed() ? "meant for this player alone" : "meant for everyone near"));
		return voice;
	}

	private static void expectBack(Smoke.Session session, SoundInstance instance, float before, String how) {
		float now = gain(session, instance);
		if (Math.abs(now - before) > 0.001F) throw new AssertionError("an ambient loop came back at gain " + now + ", not its " + before + ", after " + how);
	}

	/** The gain OpenAL has for the channel playing this sound; NaN if it has none. */
	@SuppressWarnings("unchecked")
	private static float gain(Smoke.Session session, SoundInstance instance) {
		CompletableFuture<Float> gain = new CompletableFuture<>();
		session.context().runOnClient(client -> {
			try {
				Object engine = field(client.getSoundManager(), "soundEngine");
				var channels = (Map<SoundInstance, ChannelAccess.ChannelHandle>) field(engine, "instanceToChannel");
				ChannelAccess.ChannelHandle handle = channels.get(instance);
				if (handle == null) gain.complete(Float.NaN);
				else handle.execute(channel -> gain.complete(AL10.alGetSourcef(((ChannelAccessor) channel).pandorical$source(), AL10.AL_GAIN)));
			} catch (ReflectiveOperationException e) {
				gain.completeExceptionally(e);
			}
		});
		for (int i = 0; i < 40 && !gain.isDone(); i++) session.waitTicks(1);
		return gain.getNow(Float.NaN);
	}

	private static Object field(Object owner, String name) throws ReflectiveOperationException {
		var field = owner.getClass().getDeclaredField(name);
		field.setAccessible(true);
		return field.get(owner);
	}
}
