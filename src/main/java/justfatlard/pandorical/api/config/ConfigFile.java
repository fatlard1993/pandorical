package justfatlard.pandorical.api.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonParseException;
import justfatlard.pandorical.ConfigFiles;
import justfatlard.pandorical.Pandorical;

import java.io.IOException;
import java.io.Reader;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * A mod's config, kept as JSON in the game's config folder and shown as settings on its page.
 *
 * <p>The class is plain fields with a no-argument constructor, whose initial values are the
 * defaults; the file holds the same fields by name, so a file written by Cloth Config's
 * AutoConfig with its Gson serializer reads as it is. A file that will not parse is set aside
 * next to itself and the defaults are used, rather than written over.
 *
 * <p>The file holds only what differs from the defaults, so a setting nobody changed follows the
 * mod's default when a new version changes it. A file written whole, by an older Pandorical, holds
 * every default of its day; a field's {@link Entry#was} names those, and a value equal to one of
 * them reads as today's default.
 */
public final class ConfigFile<T> {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

	private final Path path;
	private final Class<T> type;
	private T value;
	private final List<Runnable> listeners = new ArrayList<>();

	private ConfigFile(Path path, Class<T> type, T value) {
		this.path = path;
		this.type = type;
		this.value = value;
	}

	/** Read {@code path}, or the defaults where there is no file yet; either way the file is written back with only what differs from them. */
	public static <T> ConfigFile<T> open(Path path, Class<T> type) {
		T read = null;
		if (Files.exists(path)) {
			try (Reader reader = Files.newBufferedReader(path)) {
				JsonElement tree = JsonParser.parseReader(reader);
				if (tree.isJsonObject()) forgetFormerDefaults(tree.getAsJsonObject(), type);
				read = GSON.fromJson(tree, type);
			} catch (IOException | JsonParseException e) {
				Path aside = ConfigFiles.setAside(path);
				Pandorical.LOGGER.warn("[pandorical] {} would not read, so the defaults are used{}", path.getFileName(),
					aside == null ? "" : "; the file is kept as " + aside.getFileName(), e);
			}
		}
		ConfigFile<T> file = new ConfigFile<>(path, type, read != null ? read : fresh(type));
		file.save();
		return file;
	}

	/** The live values: read them freely, and call {@link #save()} after changing one from code. */
	public T get() {
		return value;
	}

	/** A new instance holding the defaults. */
	public T defaults() {
		return fresh(type);
	}

	public Class<T> type() {
		return type;
	}

	public Path path() {
		return path;
	}

	/** Told after any change from the page or a command, once the file is written. */
	public ConfigFile<T> onChange(Runnable listener) {
		listeners.add(listener);
		return this;
	}

	public void save() {
		try {
			JsonObject written = GSON.toJsonTree(value).getAsJsonObject();
			JsonObject defaults = GSON.toJsonTree(fresh(type)).getAsJsonObject();
			for (String key : defaults.keySet()) {
				if (defaults.get(key).equals(written.get(key))) written.remove(key);
			}
			ConfigFiles.write(path, GSON.toJson(written));
		} catch (IOException e) {
			Pandorical.LOGGER.warn("[pandorical] could not save {}", path.getFileName(), e);
		}
	}

	/** A setting changed one of the fields: write the file and tell the listeners. */
	public void changed() {
		save();
		for (Runnable listener : listeners) listener.run();
	}

	/** A value an older default left in a file written whole is no choice: dropped, it reads as today's default. */
	private static void forgetFormerDefaults(JsonObject tree, Class<?> type) {
		for (Field field : type.getDeclaredFields()) {
			if (Modifier.isStatic(field.getModifiers()) || Modifier.isTransient(field.getModifiers())) continue;
			Entry entry = field.getAnnotation(Entry.class);
			JsonElement stored = tree.get(field.getName());
			if (entry == null || stored == null || !stored.isJsonPrimitive()) continue;
			for (String was : entry.was()) {
				if (JsonParser.parseString(was).equals(stored)) {
					tree.remove(field.getName());
					break;
				}
			}
		}
	}

	private static <T> T fresh(Class<T> type) {
		try {
			Constructor<T> constructor = type.getDeclaredConstructor();
			constructor.setAccessible(true);
			return constructor.newInstance();
		} catch (ReflectiveOperationException e) {
			throw new IllegalArgumentException(type.getName() + " needs a constructor that takes nothing", e);
		}
	}
}
