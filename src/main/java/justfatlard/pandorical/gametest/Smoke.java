package justfatlard.pandorical.gametest;

import justfatlard.pandorical.api.PandoricalApi;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.function.Consumer;

/**
 * The shared half of every mod's tests: get into a world, and fail loudly if anything on the way
 * threw.
 *
 * <p>Every mod in the suite needs the same first test - does it load, do its mixins bind, does a
 * world come up with it installed - and writing that out sixty-eight times would mean sixty-eight
 * chances to write it differently. So it lives here, where they all already compile against it.
 *
 * <p>A test that gets this far has already proved a good deal without asserting anything: a mixin
 * that no longer applies refuses the mod outright, a registration that throws takes the client down
 * with it, and a datapack that will not parse fails the world. Those are most of the ways a mod in
 * this suite actually breaks, and all of them were being checked by hand until now.
 *
 * <p>What it cannot prove is anything that needs somebody to do something. For that a mod passes
 * its own {@link Session} body, which runs with a real player in a real world - and an uncaught
 * exception on the server thread ends the test, which is exactly how a crash on the first tick of
 * an emote would have been caught before it shipped.
 */
public final class Smoke {
	private Smoke() {}

	private static final java.util.Set<String> named = new java.util.HashSet<>();

	/**
	 * The mod's own items, blocks, creatures and effects the game's language has no name for. Its namespace is its id,
	 * or its id without the suite's -justfatlard suffix.
	 */
	public static List<String> unnamed(String modId) {
		java.util.Set<String> spaces = new java.util.HashSet<>(List.of(modId, modId.replaceFirst("-justfatlard$", "")));
		net.minecraft.locale.Language language = net.minecraft.locale.Language.getInstance();
		List<String> out = new java.util.ArrayList<>();
		net.minecraft.core.registries.BuiltInRegistries.ITEM.forEach(item -> {
			var id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item);
			if (spaces.contains(id.getNamespace()) && !language.has(item.getDescriptionId())) out.add(id.toString());
		});
		net.minecraft.core.registries.BuiltInRegistries.BLOCK.forEach(block -> {
			var id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block);
			if (spaces.contains(id.getNamespace()) && !language.has(block.getDescriptionId())) out.add(id.toString());
		});
		net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.forEach(type -> {
			var id = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(type);
			if (spaces.contains(id.getNamespace()) && !language.has(type.getDescriptionId())) out.add(id.toString());
		});
		net.minecraft.core.registries.BuiltInRegistries.MOB_EFFECT.forEach(effect -> {
			var id = net.minecraft.core.registries.BuiltInRegistries.MOB_EFFECT.getKey(effect);
			if (spaces.contains(id.getNamespace()) && !language.has(effect.getDescriptionId())) out.add(id.toString());
		});
		var mod = FabricLoader.getInstance().getModContainer(modId);
		if (mod.isPresent()) {
			for (String space : spaces) {
				// Worlds, biomes and structures are data, so they are read from the mod's own files: a world
				// is named mid-sentence through WorldNames, a biome by the arena picker, a structure as a
				// player first finds one.
				unnamedIn(mod.get(), language, space, "dimension", "dimension", out);
				unnamedIn(mod.get(), language, space, "worldgen/biome", "biome", out);
				unnamedIn(mod.get(), language, space, "worldgen/structure", "structure", out);
			}
		}
		// The game names none of its structures, and Pandorical names them as a player finds one.
		if (modId.equals("pandorical")) FabricLoader.getInstance().getModContainer("minecraft")
			.ifPresent(game -> unnamedIn(game, language, "minecraft", "worldgen/structure", "structure", out));
		return out;
	}

	private static void unnamedIn(net.minecraft.locale.Language language, String space, String kind,
			java.nio.file.Path root, List<String> out) {
		try (var files = java.nio.file.Files.walk(root)) {
			files.filter(path -> path.toString().endsWith(".json")).forEach(path -> {
				String id = root.relativize(path).toString().replace('\\', '/').replaceFirst("\\.json$", "");
				if (!language.has(kind + "." + space + "." + id.replace('/', '.'))) out.add(kind + " " + space + ":" + id);
			});
		} catch (java.io.IOException unread) {
			out.add(root + " could not be read: " + unread.getMessage());
		}
	}

	private static void unnamedIn(net.fabricmc.loader.api.ModContainer mod, net.minecraft.locale.Language language,
			String space, String folder, String kind, List<String> out) {
		mod.findPath("data/" + space + "/" + folder).filter(java.nio.file.Files::isDirectory)
			.ifPresent(root -> unnamedIn(language, space, kind, root, out));
	}

	private static final java.util.Set<String> described = new java.util.HashSet<>();

	/** An em or en dash, or a hyphen standing as one between words or before what the game fills in. */
	static final java.util.regex.Pattern DASH =
		java.util.regex.Pattern.compile("[\u2014\u2013]|[\\p{L}.,!?)\"'`*\\]]\\s+-\\s+[\\p{L}(\"'`\\[*%]");

		/** Words a name keeps small inside it, as in "Tome of Experience". */
	private static final java.util.Set<String> SMALL_WORDS = java.util.Set.of(
		"a", "an", "the", "of", "to", "in", "on", "and", "or", "for", "with", "by", "at", "as", "from");
	private static final java.util.regex.Pattern NAME_KEY =
		java.util.regex.Pattern.compile("(item|block|entity|effect|biome|structure)\\.[^.]+\\.[^.]+");

	/**
	 * The names in the mod's own English lang file not in Title Case, as every name in the game is:
	 * "Owl Plushie", not "Owl plushie". Items, blocks, creatures, effects, biomes and structures; a
	 * world's name is not among them, as it is written to stand mid-sentence ("the geode").
	 */
	public static List<String> lowercased(String modId) {
		var mod = FabricLoader.getInstance().getModContainer(modId);
		if (mod.isEmpty()) return List.of();
		List<String> out = new java.util.ArrayList<>();
		for (String space : new java.util.LinkedHashSet<>(List.of(modId, modId.replaceFirst("-justfatlard$", "")))) {
			var file = mod.get().findPath("assets/" + space + "/lang/en_us.json");
			if (file.isEmpty()) continue;
			try (var reader = java.nio.file.Files.newBufferedReader(file.get())) {
				var json = com.google.gson.JsonParser.parseReader(reader);
				if (!json.isJsonObject()) continue;
				for (var entry : json.getAsJsonObject().entrySet()) {
					if (!entry.getValue().isJsonPrimitive() || !NAME_KEY.matcher(entry.getKey()).matches()) continue;
					String name = entry.getValue().getAsString();
					String[] words = name.trim().split("\\s+");
					for (int i = 0; i < words.length; i++) {
						String word = words[i].replaceFirst("^[(\"']+", "");
						if (word.isEmpty() || !Character.isLowerCase(word.charAt(0))) continue;
						if (i > 0 && SMALL_WORDS.contains(word.toLowerCase(java.util.Locale.ROOT))) continue;
						out.add(entry.getKey() + " \"" + name + "\"");
						break;
					}
				}
			} catch (java.io.IOException | RuntimeException unread) {
				out.add(file.get() + " could not be read: " + unread.getMessage());
			}
		}
		return out;
	}

/**
	 * The entries of the mod's own English lang file, the notes of its changelog and the lines of its
	 * README outside code that join with a dash, which the suite's text does not: a colon, a comma or
	 * a full stop does it plainly. Read from the mod's files, under its id and its id without
	 * -justfatlard, so another mod's entries are not taken for its own.
	 */
	public static List<String> dashed(String modId) {
		var mod = FabricLoader.getInstance().getModContainer(modId);
		if (mod.isEmpty()) return List.of();
		List<String> out = new java.util.ArrayList<>();
		for (String space : new java.util.LinkedHashSet<>(List.of(modId, modId.replaceFirst("-justfatlard$", "")))) {
			var file = mod.get().findPath("assets/" + space + "/lang/en_us.json");
			if (file.isEmpty()) continue;
			try (var reader = java.nio.file.Files.newBufferedReader(file.get())) {
				var json = com.google.gson.JsonParser.parseReader(reader);
				if (!json.isJsonObject()) continue;
				for (var entry : json.getAsJsonObject().entrySet()) {
					if (!entry.getValue().isJsonPrimitive()) continue;
					String text = entry.getValue().getAsString();
					if (DASH.matcher(text).find()) out.add(entry.getKey() + " \"" + text + "\"");
				}
			} catch (java.io.IOException | RuntimeException unread) {
				out.add(file.get() + " could not be read: " + unread.getMessage());
			}
		}
		var changelog = mod.get().findPath("pandorical.changelog.json");
		if (changelog.isPresent()) {
			try (var reader = java.nio.file.Files.newBufferedReader(changelog.get())) {
				dashedIn(com.google.gson.JsonParser.parseReader(reader), "changelog", out);
			} catch (java.io.IOException | RuntimeException unread) {
				out.add(changelog.get() + " could not be read: " + unread.getMessage());
			}
		}
		java.nio.file.Path readme = readmeOf(mod.get());
		if (readme != null) {
			dashedIn(readme, "README", out);
			for (java.nio.file.Path page : docsOf(readme)) dashedIn(page, "docs/" + page.getFileName(), out);
		}
		return out;
	}

	private static void dashedIn(java.nio.file.Path markdown, String where, List<String> out) {
		try {
			for (var line : justfatlard.pandorical.settings.ModCatalog.flatten(java.nio.file.Files.readString(markdown))) {
				if (line.kind() != justfatlard.pandorical.settings.ModCatalog.Kind.CODE && DASH.matcher(line.text()).find()) {
					out.add(where + " \"" + line.text() + "\"");
				}
			}
		} catch (java.io.IOException | RuntimeException unread) {
			out.add(markdown + " could not be read: " + unread.getMessage());
		}
	}

	/**
	 * The docs pages beside a README, which the mod's page shows as well: {@code docs_<archivesName>/}
	 * beside {@code README_<archivesName>.md} in a jar, and a project's {@code docs/} when its build
	 * packs them.
	 */
	private static List<java.nio.file.Path> docsOf(java.nio.file.Path readme) {
		String name = readme.getFileName().toString();
		if (name.equals("README.md")) {
			try {
				if (!java.nio.file.Files.readString(readme.resolveSibling("build.gradle")).contains("from(\"docs\")")) return List.of();
			} catch (java.io.IOException | RuntimeException unread) {
				return List.of();
			}
		}
		java.nio.file.Path folder = readme.resolveSibling("docs" + name.substring("README".length(), name.length() - ".md".length()));
		if (!java.nio.file.Files.isDirectory(folder)) return List.of();
		try (var files = java.nio.file.Files.list(folder)) {
			return files.filter(p -> p.getFileName().toString().endsWith(".md")).sorted().toList();
		} catch (java.io.IOException unlisted) {
			return List.of();
		}
	}

	/** Every string in a changelog, its overview and its notes alike, that joins with a dash. */
	private static void dashedIn(com.google.gson.JsonElement json, String where, List<String> out) {
		if (json.isJsonPrimitive() && json.getAsJsonPrimitive().isString()) {
			if (DASH.matcher(json.getAsString()).find()) out.add(where + " \"" + json.getAsString() + "\"");
		} else if (json.isJsonArray()) {
			for (var each : json.getAsJsonArray()) dashedIn(each, where, out);
		} else if (json.isJsonObject()) {
			for (var entry : json.getAsJsonObject().entrySet()) dashedIn(entry.getValue(), where + " " + entry.getKey(), out);
		}
	}

	/**
	 * The README the mod's page shows: beside the licence in its jar, or, for a mod run from its
	 * own build folders as a mod's own tests run it, the one in the project those folders are in.
	 */
	private static java.nio.file.@org.jspecify.annotations.Nullable Path readmeOf(net.fabricmc.loader.api.ModContainer mod) {
		for (java.nio.file.Path root : mod.getRootPaths()) {
			try (var files = java.nio.file.Files.list(root)) {
				var found = files.filter(p -> {
					String name = p.getFileName().toString();
					return name.startsWith("README") && name.endsWith(".md");
				}).findFirst();
				if (found.isPresent()) return found.get();
			} catch (java.io.IOException | RuntimeException unlisted) {
				continue;
			}
			if (!"file".equals(root.getFileSystem().provider().getScheme())) continue;
			for (java.nio.file.Path up = root.toAbsolutePath().getParent(); up != null; up = up.getParent()) {
				if (java.nio.file.Files.isRegularFile(up.resolve("build.gradle"))) {
					java.nio.file.Path readme = up.resolve("README.md");
					if (java.nio.file.Files.isRegularFile(readme)) return readme;
					break;
				}
			}
		}
		return null;
	}

	/**
	 * The mod's commands with nothing said of them on its page, once a world has built the game's
	 * commands. Only a mod that knows Pandorical can say anything, so one that does not is let be.
	 */
	public static List<String> undescribed(String modId) {
		var mod = FabricLoader.getInstance().getModContainer(modId);
		if (mod.isEmpty()) return List.of();
		boolean knows = modId.equals("pandorical") || mod.get().getMetadata().getDependencies().stream()
			.anyMatch(dependency -> dependency.getModId().equals("pandorical")
				&& dependency.getKind() != net.fabricmc.loader.api.metadata.ModDependency.Kind.BREAKS
				&& dependency.getKind() != net.fabricmc.loader.api.metadata.ModDependency.Kind.CONFLICTS);
		return knows ? justfatlard.pandorical.settings.ModCommands.undescribed(modId) : List.of();
	}

	/** Once per mod, and only once there are commands to read. */
	private static void checkDescribed(String modId) {
		if (!justfatlard.pandorical.settings.ModCommands.known() || !described.add(modId)) return;
		List<String> undescribed = undescribed(modId);
		if (!undescribed.isEmpty()) {
			throw new AssertionError(modId + " says nothing of " + String.join(", ", undescribed)
				+ ": its page in the mod menu lists the command with no word of what it is for; describe it with PandoricalApi.commandHelp()");
		}
	}

	/**
	 * Whether this is the thorough run.
	 *
	 * <p>Two levels because they answer different questions and cost different amounts. A smoke run
	 * is "is this mod broken", is meant to be run over the whole suite before a deploy, and has to
	 * stay short enough that somebody actually does. A full run is "does this mod work", drives
	 * screens and clicks, and is worth the minutes when the mod itself has changed.
	 *
	 * <p>So a smoke run reaches a world once, through the first {@link #run} it meets, and runs no
	 * bodies; every body is the full run's. A test that makes its own world returns straight away
	 * unless this is true.
	 */
	public static boolean full() {
		// Chosen by -Ptest.level=full, and read in one place for client and server tests alike.
		return ServerSmoke.full();
	}

	/** Set once a smoke run has been into a world: one join answers "does it load" for the run. */
	private static boolean reachedAtSmoke = false;

	/** A world that is up, with a player in it, for the length of one test. */
	public static final class Session {
		private final ClientGameTestContext context;
		private final TestSingleplayerContext world;
		private final TestServerConnection connection;

		private Session(ClientGameTestContext context, TestSingleplayerContext world,
				TestServerConnection connection) {
			this.context = context;
			this.world = world;
			this.connection = connection;
		}

		public ClientGameTestContext context() { return context; }

		public ServerPlayer player() { return connection.getServerPlayer(); }

		public boolean full() { return Smoke.full(); }

		public void waitTicks(int ticks) { context.waitTicks(ticks); }

		/** Run something on the server thread, and wait for it. */
		public void onServer(Consumer<MinecraftServer> what) {
			world.getServer().runOnServer(what::accept);
		}

		/**
		 * Run a command as the player, exactly as typing it would.
		 *
		 * <p>Through the player's own source rather than the console's, so a command that refuses
		 * the console, or that reads where the caller is standing, behaves as it does in play.
		 */
		public void command(String command) {
			onServer(server -> server.getCommands().performPrefixedCommand(
				player().createCommandSourceStack(), command.startsWith("/")
					? command.substring(1) : command));
		}
	}

	/** A mod that loads and reaches a world, with nothing else asked of it. */
	public static void run(ClientGameTestContext context, String modId) {
		run(context, modId, session -> {});
	}

	/**
	 * @param modId the mod under test, checked as loaded before anything else: a test source set
	 *              that has quietly stopped including its own mod would otherwise pass by testing
	 *              nothing at all
	 * @param body  what this mod wants doing with a world and a player, once there is one
	 */
	public static void run(ClientGameTestContext context, String modId, Consumer<Session> body) {
		if (!FabricLoader.getInstance().isModLoaded(modId)) {
			throw new AssertionError(modId + " is not loaded: the test is testing nothing");
		}
		if (named.add(modId)) {
			List<String> unnamed = unnamed(modId);
			if (!unnamed.isEmpty()) {
				throw new AssertionError(modId + " has no name in its lang file for " + String.join(", ", unnamed)
					+ ": the game shows the raw key wherever it names a thing without its stack, as Block Tip and the statistics screen do, and a world, biome or structure reads as its id");
			}
			List<String> lowercased = lowercased(modId);
			if (!lowercased.isEmpty()) {
				throw new AssertionError(modId + " names things not in Title Case: " + String.join(", ", lowercased)
					+ ": every name in the game capitalizes its words, as Owl Plushie");
			}
			List<String> dashed = dashed(modId);
			if (!dashed.isEmpty()) {
				throw new AssertionError(modId + "'s text joins with a dash in " + String.join(", ", dashed)
					+ ": the suite's text uses a colon, a comma or a full stop");
			}
		}
		checkDescribed(modId);
		if (!full()) {
			if (reachedAtSmoke) return;
			reachedAtSmoke = true;
			body = session -> {};
		}

		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			world.getServer().waitFor(server -> PandoricalApi.isAvailable(connection.getServerPlayer()));
			// Long enough for anything that registers on join to have done so and thrown if it was
			// going to.
			context.waitTicks(20);
			checkDescribed(modId);

			body.accept(new Session(context, world, connection));

			// After the body, because the thing it did may only fall over on a later tick - which
			// is precisely what a burst of particles counting itself down does.
			context.waitTicks(40);
		}
		// Closing a world while it is still coming out of a pause deadlocks the harness's own tick
		// lock; the existing tests learned this the hard way.
		context.waitTicks(10);
	}
}
