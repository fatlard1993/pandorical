package justfatlard.pandorical.npc;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Iterator;
import java.util.Set;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.MemoryCacheImageInputStream;
import justfatlard.pandorical.Pandorical;
import justfatlard.pandorical.api.PandoricalApi;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

/**
 * Skin images the server holds, each kept once under the world as
 * {@code pandorical/npc_skins/<sha1>.png} and handed to Pandorical's clients the first time an NPC
 * wearing it loads.
 *
 * <p>Every image must be a 64x64 PNG, the layout every skin since 1.8 uses; nothing larger than
 * {@link #MAX_BYTES} is kept, and the image's size is read from its header before any of it is
 * decoded. Where the bytes come from (a mod's jar, an op's file, a URL) is the caller's.
 */
public final class NpcSkins {
	private NpcSkins() {}

	public static final int MAX_BYTES = 64 * 1024;
	/** Every skin is this many pixels square. */
	public static final int SIZE = 64;
	private static final byte[] PNG_SIGNATURE = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};

	/** The images handed to Pandorical in this server's life; it keeps them until it stops. */
	private static final Set<String> SENT = new HashSet<>();

	private static Path stored(MinecraftServer server) {
		return server.getWorldPath(LevelResource.ROOT).resolve("pandorical").resolve("npc_skins");
	}

	/** Where npcd kept the same images before its NPCs were Pandorical's: still read, never written. */
	private static Path legacy(MinecraftServer server) {
		return server.getWorldPath(LevelResource.ROOT).resolve("npcd").resolve("skins");
	}

	/**
	 * A skin image kept under the world, for an NPC to wear: one a mod ships, an op's from a file, a
	 * player's from a URL. Checked here whatever its source: a 64x64 PNG no larger than
	 * {@link #MAX_BYTES}. Runs on the calling thread.
	 */
	public static Skin.Image fromBytes(MinecraftServer server, byte[] png, boolean slim) throws SkinException {
		if (png.length > MAX_BYTES) throw new SkinException("The skin is over " + MAX_BYTES / 1024 + " KB");
		return keep(server, png, slim);
	}

	private static Skin.Image keep(MinecraftServer server, byte[] png, boolean slim) {
		check(png);
		String sha1 = sha1(png);
		Path directory = stored(server);
		Path file = directory.resolve(sha1 + ".png");
		try {
			Files.createDirectories(directory);
			if (!Files.exists(file)) write(directory, file, png);
		} catch (IOException e) {
			throw new SkinException("Could not keep the skin: " + e.getMessage());
		}
		return new Skin.Image(sha1, slim);
	}

	/**
	 * Through a temporary file beside it, so a crash or a full disk mid-write never leaves a torn
	 * image under the name of its hash, which nothing would ever write again.
	 */
	private static void write(Path directory, Path file, byte[] png) throws IOException {
		Path temporary = Files.createTempFile(directory, file.getFileName().toString(), ".tmp");
		try {
			Files.write(temporary, png);
			try {
				Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			} catch (AtomicMoveNotSupportedException e) {
				Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
			}
		} finally {
			Files.deleteIfExists(temporary);
		}
	}

	/**
	 * A PNG of {@link #SIZE} by {@link #SIZE}, its size read from the header before a pixel is
	 * decoded: a small file can claim to be tens of thousands of pixels a side, and decoding it
	 * first would ask for gigabytes.
	 */
	public static void check(byte[] png) {
		if (png.length < PNG_SIGNATURE.length || !Arrays.equals(png, 0, PNG_SIGNATURE.length, PNG_SIGNATURE, 0, PNG_SIGNATURE.length)) {
			throw new SkinException("That is not a PNG image");
		}
		Iterator<ImageReader> readers = ImageIO.getImageReadersByFormatName("png");
		if (!readers.hasNext()) throw new SkinException("This server cannot read PNG images");
		ImageReader reader = readers.next();
		// In memory, never ImageIO's file cache.
		try (ImageInputStream in = new MemoryCacheImageInputStream(new ByteArrayInputStream(png))) {
			reader.setInput(in, true, true);
			int width = reader.getWidth(0);
			int height = reader.getHeight(0);
			if (width != SIZE || height != SIZE) {
				throw new SkinException("A skin is " + SIZE + "x" + SIZE + "; that image is " + width + "x" + height);
			}
			reader.read(0);
		} catch (SkinException e) {
			throw e;
		} catch (IOException | RuntimeException e) {
			throw new SkinException("That is not a PNG image");
		} finally {
			reader.dispose();
		}
	}

	/** Hands the image to Pandorical's clients, once per server life. Quiet if the file has gone. */
	static void send(MinecraftServer server, Skin.Image skin) {
		if (SENT.contains(skin.sha1() + skin.slim())) return;
		Path file = stored(server).resolve(skin.sha1() + ".png");
		if (!Files.exists(file)) file = legacy(server).resolve(skin.sha1() + ".png");
		try {
			byte[] png = Files.readAllBytes(file);
			PandoricalApi.skins().set(server, skin.subject(), png, skin.slim());
			SENT.add(skin.sha1() + skin.slim());
		} catch (IOException e) {
			Pandorical.LOGGER.warn("[{}] Skin {} is missing from the world's pandorical/npc_skins", Pandorical.MOD_ID, skin.sha1());
		}
	}

	static void forgetAll() {
		SENT.clear();
	}

	private static String sha1(byte[] bytes) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(bytes));
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	public static final class SkinException extends RuntimeException {
		public SkinException(String message) {
			super(message, null, false, false);
		}
	}
}
