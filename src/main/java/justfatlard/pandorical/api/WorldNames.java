package justfatlard.pandorical.api;

import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/**
 * A world's name as it reads mid-sentence: "the Nether", "the End", "the classroom". The game names
 * none of its dimensions, so each is looked up under {@code dimension.<namespace>.<path>} in the lang
 * file of the mod that adds it, and the game's three have their names here. A dimension nobody named
 * reads as "the" and its id in words, which is still a sentence, never "the the_nether".
 */
public final class WorldNames {
	private WorldNames() {}

	/** The name to put in chat or on a screen, read in the player's own language. */
	public static Component of(ResourceKey<Level> dimension) {
		return Component.translatableWithFallback(key(dimension), fallback(dimension));
	}

	/** The name as a string, read in the server's language, for text built as a string. */
	public static String plain(ResourceKey<Level> dimension) {
		return Language.getInstance().getOrDefault(key(dimension), fallback(dimension));
	}

	public static String key(ResourceKey<Level> dimension) {
		return "dimension." + dimension.identifier().getNamespace() + "." + dimension.identifier().getPath();
	}

	static String fallback(ResourceKey<Level> dimension) {
		return fallback(dimension.identifier());
	}

	static String fallback(Identifier world) {
		if (world.getNamespace().equals("minecraft")) {
			switch (world.getPath()) {
				case "overworld": return "the Overworld";
				case "the_nether": return "the Nether";
				case "the_end": return "the End";
				default: break;
			}
		}
		String words = world.getPath().replace('_', ' ');
		return words.startsWith("the ") ? words : "the " + words;
	}
}
