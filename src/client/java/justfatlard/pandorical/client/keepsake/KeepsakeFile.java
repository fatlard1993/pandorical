package justfatlard.pandorical.client.keepsake;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import justfatlard.pandorical.ConfigFiles;
import justfatlard.pandorical.Pandorical;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;

/** What one server, reached at one address, left with one account's name. */
record KeepsakeFile(Path folder, String serverId, String address, String account) {
	private static final Gson GSON = new Gson();

	/** The id becomes part of a file name, so one not shaped like a server's is given no file. */
	private boolean named() {
		return serverId != null && serverId.matches("[0-9a-f-]{36}");
	}

	private Path own() {
		return folder.resolve(serverId + "@" + hash(address) + "@" + hash(account) + ".json");
	}

	/** Written before keepsakes were kept by account: whose they are is not known, so any account may offer them. */
	private Path shared() {
		return folder.resolve(serverId + "@" + hash(address) + ".json");
	}

	Map<String, String> read() {
		if (!named()) return new HashMap<>();
		Path file = Files.exists(own()) ? own() : shared();
		if (!Files.exists(file)) return new HashMap<>();
		try {
			Map<String, String> values = GSON.fromJson(Files.readString(file), new TypeToken<Map<String, String>>() {}.getType());
			return values == null ? new HashMap<>() : new HashMap<>(values);
		} catch (IOException | RuntimeException e) {
			Pandorical.LOGGER.warn("[pandorical] could not read {}: {}", file, e.getMessage());
			return new HashMap<>();
		}
	}

	void write(Map<String, String> values) {
		if (!named()) return;
		try {
			Files.createDirectories(folder);
			ConfigFiles.write(own(), GSON.toJson(values));
		} catch (IOException e) {
			Pandorical.LOGGER.warn("[pandorical] could not write {}: {}", own(), e.getMessage());
		}
	}

	private static String hash(String text) {
		try {
			byte[] digest = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(digest, 0, 8);
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}
}
