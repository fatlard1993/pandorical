package justfatlard.pandorical.config;

import justfatlard.pandorical.api.config.Color;
import justfatlard.pandorical.api.config.ConfigFile;
import justfatlard.pandorical.api.config.Entry;
import justfatlard.pandorical.api.config.Label;
import justfatlard.pandorical.api.config.Note;
import justfatlard.pandorical.api.config.Range;
import justfatlard.pandorical.api.config.Restart;
import justfatlard.pandorical.api.config.Section;
import justfatlard.pandorical.api.config.Text;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * A config class read into settings, field by field in declaration order, for whichever settings
 * API is taking them: the server's for a server config, the client's for a client one.
 */
public final class ConfigBinding {
	private ConfigBinding() {}

	/** What every setting has, whatever its kind. */
	public record Key(String key, String label, String description, boolean restart) {}

	/** Where the settings go: one implementation per settings API. */
	public interface Sink {
		void section(String title, String description, boolean collapsed);

		void note(String text);

		void toggle(Key key, boolean fallback, Supplier<Boolean> get, Consumer<Boolean> set);

		void number(Key key, int min, int max, int step, int fallback, Supplier<Integer> get, Consumer<Integer> set);

		void decimal(Key key, double min, double max, double step, double fallback, Supplier<Double> get, Consumer<Double> set);

		void text(Key key, int maxLength, String fallback, Supplier<String> get, Consumer<String> set);

		void color(Key key, boolean alpha, int fallback, Supplier<Integer> get, Consumer<Integer> set);

		void choice(Key key, Map<String, String> options, String fallback, Supplier<String> get, Consumer<String> set);

		void strings(Key key, int maxLength, List<String> fallback, Supplier<List<String>> get, Consumer<List<String>> set);
	}

	private static final int TEXT_LENGTH = 256;

	public static <T> void bind(ConfigFile<T> file, Sink sink) {
		T defaults = file.defaults();
		for (Field field : file.type().getDeclaredFields()) {
			int modifiers = field.getModifiers();
			if (Modifier.isStatic(modifiers) || Modifier.isTransient(modifiers) || field.isSynthetic()) continue;
			field.setAccessible(true);
			Section section = field.getAnnotation(Section.class);
			if (section != null) sink.section(section.value(), section.description(), section.collapsed());
			Note note = field.getAnnotation(Note.class);
			if (note != null) sink.note(note.value());
			bindField(file, field, read(field, defaults), sink);
		}
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static <T> void bindField(ConfigFile<T> file, Field field, Object fallback, Sink sink) {
		Entry entry = field.getAnnotation(Entry.class);
		Key key = new Key(field.getName(),
			entry != null && !entry.label().isEmpty() ? entry.label() : readable(field.getName()),
			entry != null ? entry.description() : "",
			field.isAnnotationPresent(Restart.class));
		Range range = field.getAnnotation(Range.class);
		Text text = field.getAnnotation(Text.class);
		int maxLength = text != null ? text.maxLength() : TEXT_LENGTH;
		Class<?> type = field.getType();
		// A field the file left out, or held as null, reads as its default.
		Supplier<Object> get = () -> {
			Object value = read(field, file.get());
			return value == null ? fallback : value;
		};
		Consumer<Object> set = value -> {
			write(field, file.get(), value);
			file.changed();
		};

		if (type == boolean.class || type == Boolean.class) {
			sink.toggle(key, (Boolean) fallback, () -> (Boolean) get.get(), set::accept);
		} else if ((type == int.class || type == Integer.class) && field.isAnnotationPresent(Color.class)) {
			sink.color(key, field.getAnnotation(Color.class).alpha(), (Integer) fallback, () -> (Integer) get.get(), set::accept);
		} else if (type == int.class || type == Integer.class) {
			int min = range != null ? (int) range.min() : Integer.MIN_VALUE;
			int max = range != null ? (int) range.max() : Integer.MAX_VALUE;
			int step = range != null ? Math.max(1, (int) range.step()) : 1;
			sink.number(key, min, max, step, (Integer) fallback, () -> (Integer) get.get(), set::accept);
		} else if (type == double.class || type == Double.class || type == float.class || type == Float.class) {
			boolean single = type == float.class || type == Float.class;
			double min = range != null ? range.min() : -1_000_000;
			double max = range != null ? range.max() : 1_000_000;
			double step = range != null ? range.step() : 0.1;
			sink.decimal(key, min, max, step, ((Number) fallback).doubleValue(), () -> ((Number) get.get()).doubleValue(),
				value -> set.accept(single ? (Object) value.floatValue() : value));
		} else if (type == String.class) {
			sink.text(key, maxLength, (String) fallback, () -> (String) get.get(), set::accept);
		} else if (type.isEnum()) {
			Map<String, String> options = new LinkedHashMap<>();
			for (Object constant : type.getEnumConstants()) {
				Enum<?> value = (Enum<?>) constant;
				options.put(value.name(), labelOf(type, value));
			}
			sink.choice(key, options, ((Enum<?>) fallback).name(), () -> ((Enum<?>) get.get()).name(),
				name -> set.accept(Enum.valueOf((Class) type, name)));
		} else if (List.class.isAssignableFrom(type) && listOfStrings(field)) {
			sink.strings(key, maxLength, List.copyOf((List<String>) fallback), () -> List.copyOf((List<String>) get.get()),
				value -> set.accept(new ArrayList<>(value)));
		} else {
			throw new IllegalArgumentException(field.getDeclaringClass().getName() + "." + field.getName()
				+ " is a " + type.getSimpleName() + ", which has no setting: use boolean, int, double, float, String, an enum or List<String>, or mark it transient");
		}
	}

	private static boolean listOfStrings(Field field) {
		return field.getGenericType() instanceof ParameterizedType generic
			&& generic.getActualTypeArguments().length == 1
			&& generic.getActualTypeArguments()[0] == String.class;
	}

	private static String labelOf(Class<?> type, Enum<?> value) {
		try {
			Label label = type.getField(value.name()).getAnnotation(Label.class);
			if (label != null) return label.value();
		} catch (NoSuchFieldException ignored) {
		}
		return readable(value.name());
	}

	/** {@code showHealth} and {@code SHOW_HEALTH} both read as "Show health". */
	static String readable(String name) {
		String spaced = name.contains("_") ? name.toLowerCase(Locale.ROOT).replace('_', ' ')
			: name.replaceAll("([a-z0-9])([A-Z])", "$1 $2").toLowerCase(Locale.ROOT);
		return spaced.isEmpty() ? name : Character.toUpperCase(spaced.charAt(0)) + spaced.substring(1);
	}

	private static Object read(Field field, Object owner) {
		try {
			return field.get(owner);
		} catch (IllegalAccessException e) {
			throw new IllegalStateException(e);
		}
	}

	private static void write(Field field, Object owner, Object value) {
		try {
			field.set(owner, value);
		} catch (IllegalAccessException e) {
			throw new IllegalStateException(e);
		}
	}
}
