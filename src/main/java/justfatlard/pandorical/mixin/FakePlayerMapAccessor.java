package justfatlard.pandorical.mixin;

import net.fabricmc.fabric.api.entity.FakePlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;

/**
 * Fabric's cache of fake players, keyed strongly on the level each was made for and never emptied:
 * every server that called {@link FakePlayer#get} stays in memory after it stops. Pandorical empties
 * it as a server stops.
 */
@Mixin(FakePlayer.class)
public interface FakePlayerMapAccessor {
	@Accessor("FAKE_PLAYER_MAP")
	static Map<?, FakePlayer> pandorical$fakePlayers() {
		throw new AssertionError("mixin");
	}
}
