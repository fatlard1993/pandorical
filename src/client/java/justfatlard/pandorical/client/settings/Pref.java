package justfatlard.pandorical.client.settings;

import com.google.gson.Gson;
import justfatlard.pandorical.settings.Colors;

import java.util.List;
import java.util.function.Function;

/**
 * One stored client setting, read from the preferences file once and kept, since what reads it
 * often asks every frame. A value the file cannot give back reads as the fallback.
 */
public final class Pref<T> {
	private static final Gson GSON = new Gson();

	public final String key;
	public final T fallback;
	private final Function<String, T> parse;
	private final Function<T, String> format;
	private T value;

	private Pref(String key, T fallback, Function<String, T> parse, Function<T, String> format) {
		this.key = key;
		this.fallback = fallback;
		this.parse = parse;
		this.format = format;
	}

	public static Pref<Boolean> bool(String key, boolean fallback) {
		return new Pref<>(key, fallback, Boolean::parseBoolean, String::valueOf);
	}

	public static Pref<String> string(String key, String fallback) {
		return new Pref<>(key, fallback, text -> text, text -> text);
	}

	public static Pref<Integer> integer(String key, int fallback) {
		return new Pref<>(key, fallback, text -> Integer.parseInt(text.strip()), String::valueOf);
	}

	/** A colour as ARGB, kept in the file as the settings screen writes one. */
	public static Pref<Integer> color(String key, int fallback) {
		return new Pref<>(key, fallback, text -> Colors.parse(text, true), argb -> Colors.format(argb, true));
	}

	public static Pref<List<String>> strings(String key) {
		return strings(key, List.of());
	}

	public static Pref<List<String>> strings(String key, List<String> fallback) {
		return new Pref<>(key, List.copyOf(fallback), text -> {
			String[] read = GSON.fromJson(text, String[].class);
			return read == null ? List.of() : List.of(read);
		}, GSON::toJson);
	}

	public T get() {
		if (value == null) {
			try {
				value = parse.apply(ClientPrefs.get(key, format.apply(fallback)));
			} catch (RuntimeException e) {
				value = fallback;
			}
			if (value == null) value = fallback;
		}
		return value;
	}

	public void set(T next) {
		value = next;
		ClientPrefs.set(key, format.apply(next));
	}
}
