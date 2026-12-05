package justfatlard.pandorical.settings;

import org.jspecify.annotations.Nullable;

import java.util.Locale;

/** Colours as players type them, read the one way the page, the command and the client screen all share. */
public final class Colors {
	private Colors() {}

	/**
	 * {@code #RRGGBB}, or with {@code alpha} also {@code #AARRGGBB}; the hash is optional. Without
	 * alpha the colour comes back opaque, whatever was typed.
	 *
	 * @return the colour as ARGB, or null when the text is not one
	 */
	public static @Nullable Integer parse(String typed, boolean alpha) {
		String hex = typed.strip();
		if (hex.startsWith("#")) hex = hex.substring(1);
		if (hex.length() != 6 && !(alpha && hex.length() == 8)) return null;
		try {
			long value = Long.parseLong(hex, 16);
			int argb = (int) (hex.length() == 6 ? value | 0xFF000000L : value);
			return alpha ? argb : argb | 0xFF000000;
		} catch (NumberFormatException e) {
			return null;
		}
	}

	public static String format(int argb, boolean alpha) {
		return alpha ? String.format(Locale.ROOT, "#%08X", argb) : String.format(Locale.ROOT, "#%06X", argb & 0xFFFFFF);
	}
}
