package justfatlard.pandorical.settings;

import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import justfatlard.pandorical.protocol.ClientModAboutC2S;
import justfatlard.pandorical.protocol.ModIconS2C;
import net.fabricmc.loader.api.metadata.CustomValue;
import net.fabricmc.loader.api.metadata.ModMetadata;
import net.fabricmc.loader.api.metadata.Person;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

public final class ModCatalog {
    private ModCatalog() {}

    public record ModInfo(String id, String name, String version, String authors, String description, List<Line> readme) {}

    public enum Kind {
        /** {@code level} is the depth, 1 for a title. */
        HEADING,
        TEXT,
        /** {@code level} is the nesting, from 0. */
        BULLET,
        /** Text starts with the number and a dot. */
        NUMBERED,
        /** One verbatim line; a run of them is one block. */
        CODE,
        QUOTE,
        RULE
    }

    public record Line(Kind kind, int level, String text) {
        public Line(Kind kind, String text) {
            this(kind, 0, text);
        }
    }

    /**
     * One page of a mod's docs: the file it was read from in the jar's {@code docs_<archivesName>/}
     * folder, the title it gives itself, its lines, and the pages each of those lines links to.
     */
    public record Page(String file, String title, List<Line> lines, Map<Integer, List<String>> links) {}

    /**
     * A mod's docs pages, in the order its readme first links them and then by file name, and the
     * pages each line of its readme links to. A link is to a page by its file; {@link #FRONT_PAGE}
     * is the readme itself.
     */
    public record Docs(Map<Integer, List<String>> readmeLinks, List<Page> pages) {
        public static final Docs NONE = new Docs(Map.of(), List.of());

        public @Nullable Page page(String file) {
            for (Page page : pages) {
                if (page.file().equals(file)) return page;
            }
            return null;
        }
    }

    /** A link's target when it is the readme: the page a docs page goes back to. */
    public static final String FRONT_PAGE = "";

    private static List<ModInfo> cached;
    private static Map<String, ClientModAboutC2S.About> abouts = Map.of();
    private static Map<String, Docs> docs = Map.of();

    /** The docs pages a mod installed on this side packed beside its readme. */
    public static synchronized Docs docs(String id) {
        all();
        return docs.getOrDefault(id, Docs.NONE);
    }

    public static synchronized List<ModInfo> all() {
        if (cached == null) cached = load();
        return cached;
    }

    /** What a mod installed on this side says about itself, or null for one that is not. */
    public static synchronized ClientModAboutC2S.About about(String id) {
        all();
        return abouts.get(id);
    }

    /**
     * Read off a mod's own manifest: its contact links, then any links it declared for Mod Menu, the
     * one other place mods keep them. The icon is a texture id: the game's own resources reach one
     * kept under {@code assets/}, and any other is {@link #ICON_PREFIX} and the mod's id, which
     * the client registers from {@link #iconBytes}. Clipped to what {@link ClientModAboutC2S} carries.
     */
    public static ClientModAboutC2S.About aboutOf(ModContainer container) {
        ModMetadata meta = container.getMetadata();
        Map<String, String> links = contactLinks(meta.getContact().get("homepage").orElse(null),
            meta.getContact().get("issues").orElse(null), meta.getContact().get("sources").orElse(null));
        for (var entry : meta.getContact().asMap().entrySet()) link(links, label(entry.getKey()), entry.getValue());
        CustomValue modmenu = meta.getCustomValue("modmenu");
        if (modmenu != null && modmenu.getType() == CustomValue.CvType.OBJECT) {
            CustomValue declared = modmenu.getAsObject().get("links");
            if (declared != null && declared.getType() == CustomValue.CvType.OBJECT) {
                for (var entry : declared.getAsObject()) {
                    if (entry.getValue().getType() == CustomValue.CvType.STRING) {
                        link(links, label(entry.getKey()), entry.getValue().getAsString());
                    }
                }
            }
        }
        List<ClientModAboutC2S.Link> list = new ArrayList<>();
        for (var entry : links.entrySet()) {
            if (list.size() >= 16) break;
            list.add(new ClientModAboutC2S.Link(clip(entry.getValue(), 64), entry.getKey()));
        }
        List<String> contributors = new ArrayList<>();
        for (Person person : meta.getContributors()) contributors.add(person.getName());
        List<String> bundled = new ArrayList<>();
        for (ModContainer inner : container.getContainedMods()) {
            bundled.add(inner.getMetadata().getName() + " " + inner.getMetadata().getVersion().getFriendlyString());
        }
        bundled.sort(String.CASE_INSENSITIVE_ORDER);
        return new ClientModAboutC2S.About(clip(meta.getId(), 64), clip(String.join(", ", meta.getLicense()), 256),
            clip(String.join(", ", contributors), 1024), iconTexture(meta.getId(), meta.getIconPath(32).orElse("")), list,
            clip(String.join(", ", bundled), 2048));
    }

    /**
     * A manifest's three contact links, by address, each once. Source first: a homepage that is only
     * the repository is then called what it is, as it is on the mods whose manifests leave it out.
     */
    static Map<String, String> contactLinks(String homepage, String issues, String sources) {
        Map<String, String> links = new LinkedHashMap<>();
        link(links, "Source", sources);
        link(links, "Issues", issues);
        link(links, "Homepage", homepage);
        return links;
    }

    /** By url, so a link given both as a contact and to Mod Menu is listed once, under its first name. */
    private static void link(Map<String, String> links, String label, String url) {
        if (url == null || url.length() > 512 || !isWebLink(url)) return;
        links.putIfAbsent(url, label);
    }

    /** The only links the mods screens offer to open. */
    public static boolean isWebLink(String url) {
        String lower = url.toLowerCase(Locale.ROOT);
        return lower.startsWith("https://") || lower.startsWith("http://");
    }

    /** {@code modmenu.donate} is Donate; Mod Menu's own keys carry its prefix. */
    private static String label(String key) {
        String bare = key.startsWith("modmenu.") ? key.substring("modmenu.".length()) : key;
        return bare.isEmpty() ? key : Character.toUpperCase(bare.charAt(0)) + bare.substring(1);
    }

    /** Where a mod's icon is drawn from when the game's resources cannot reach it. */
    public static final String ICON_PREFIX = "pandorical:mod_icon/";

    static String iconTexture(String modId, String path) {
        if (path.isEmpty()) return "";
        int slash = path.indexOf('/', "assets/".length());
        Identifier id = path.startsWith("assets/") && slash >= 0
            ? Identifier.tryParse(path.substring("assets/".length(), slash) + ":" + path.substring(slash + 1))
            : Identifier.tryParse(ICON_PREFIX + modId);
        return id == null || id.toString().length() > 256 ? "" : id.toString();
    }

    /** The PNG a mod names as its icon, or null for none, one missing from its jar, or one too big to send. */
    public static byte @Nullable [] iconBytes(ModContainer container) {
        String path = container.getMetadata().getIconPath(32).orElse(null);
        if (path == null) return null;
        try {
            Path file = container.findPath(path).orElse(null);
            if (file == null || Files.size(file) > ModIconS2C.MOST_BYTES) return null;
            return Files.readAllBytes(file);
        } catch (IOException e) {
            return null;
        }
    }

    private static String clip(String text, int most) {
        return text.length() <= most ? text : text.substring(0, most);
    }

    /**
     * Reads every mod's readme now, on a thread of its own, rather than on the server thread when
     * the first player arrives and is offered what's new.
     */
    public static void warmUp() {
        Thread.ofPlatform().daemon().name("pandorical-mod-catalog").start(ModCatalog::all);
    }

    public static ModInfo find(String id) {
        for (ModInfo mod : all()) {
            if (mod.id().equals(id)) return mod;
        }
        return null;
    }

    private static List<ModInfo> load() {
        List<ModInfo> mods = new ArrayList<>();
        Map<String, ClientModAboutC2S.About> read = new HashMap<>();
        Map<String, Docs> pages = new HashMap<>();
        for (ModContainer container : FabricLoader.getInstance().getAllMods()) {
            ModMetadata meta = container.getMetadata();
            // A jar nested in another mod is that mod's library, not something anyone installed.
            if (plumbing(meta.getId()) || container.getContainingMod().isPresent()) continue;
            List<String> names = new ArrayList<>();
            for (Person person : meta.getAuthors()) names.add(person.getName());
            Written written = written(container);
            mods.add(new ModInfo(meta.getId(), meta.getName(), meta.getVersion().getFriendlyString(),
                String.join(", ", names), meta.getDescription(), written.readme()));
            read.put(meta.getId(), aboutOf(container));
            if (!written.docs().pages().isEmpty()) pages.put(meta.getId(), written.docs());
        }
        abouts = Map.copyOf(read);
        docs = Map.copyOf(pages);
        mods.sort(Comparator.comparing(mod -> mod.name().toLowerCase()));
        return mods;
    }

    private static boolean plumbing(String id) {
        return id.equals("minecraft") || id.equals("java") || id.equals("fabricloader") || id.equals("mixinextras")
            || id.startsWith("fabric-") || id.equals("fabric") || id.startsWith("fabric_");
    }

    /** A mod's readme, flattened, for a client reporting its own. */
    public static List<Line> readmeOf(ModContainer container) {
        return readme(container);
    }

    /**
     * The section heading a readme puts its operator text under: installing, configuration, commands
     * for ops, datapacks, development. A readme has two readers, a player in game and a stranger
     * deciding whether to install, and this is where the one hands over to the other.
     */
    public static final String OWNERS_HEADING = "For server owners";

    /**
     * {@link #OWNERS_HEADING}'s counterpart in a client-only mod's readme, which has no server owner:
     * the one who installs and tunes it is the player.
     */
    public static final String SET_UP_HEADING = "Setting it up";

    /** A readme as a player is shown it: everything before its {@link #OWNERS_HEADING} or {@link #SET_UP_HEADING} section. */
    public static List<Line> forPlayers(List<Line> lines) {
        for (int i = 0; i < lines.size(); i++) {
            Line line = lines.get(i);
            if (line.kind() == Kind.HEADING && line.level() <= 2
                && (line.text().strip().equalsIgnoreCase(OWNERS_HEADING) || line.text().strip().equalsIgnoreCase(SET_UP_HEADING))) {
                return lines.subList(0, i);
            }
        }
        return lines;
    }

    /** Ids that are the loader's plumbing rather than somebody's mod. */
    public static boolean isPlumbing(String id) {
        return plumbing(id);
    }

    private static List<Line> readme(ModContainer container) {
        return written(container).readme();
    }

    /** A mod's readme and docs pages, as read from its jar. */
    public record Written(List<Line> readme, Docs docs) {}

    /** A mod's readme and its docs pages, for a client listing its own. */
    public static Written writtenOf(ModContainer container) {
        return written(container);
    }

    /**
     * The readme is the root's {@code README*.md}, and its docs pages are the {@code .md} files in the
     * folder named as the readme is, {@code docs} in place of {@code README}: a jar packs its readme as
     * {@code README_<archivesName>.md} and its pages under {@code docs_<archivesName>/}, so that no two
     * mods' files share a name where they all sit on one classpath.
     */
    private static Written written(ModContainer container) {
        for (Path root : container.getRootPaths()) {
            try (Stream<Path> files = Files.list(root)) {
                Path found = files.filter(p -> {
                    String name = p.getFileName().toString();
                    return name.startsWith("README") && name.endsWith(".md");
                }).findFirst().orElse(null);
                if (found == null) continue;
                String name = found.getFileName().toString();
                Path folder = root.resolve("docs" + name.substring("README".length(), name.length() - ".md".length()));
                Map<String, String> markdown = new LinkedHashMap<>();
                if (Files.isDirectory(folder)) {
                    try (Stream<Path> pages = Files.list(folder)) {
                        for (Path page : pages.sorted(Comparator.comparing(p -> p.getFileName().toString())).toList()) {
                            String file = page.getFileName().toString();
                            if (file.endsWith(".md") && Files.isRegularFile(page)) markdown.put(file, Files.readString(page, StandardCharsets.UTF_8));
                        }
                    }
                }
                return read(Files.readString(found, StandardCharsets.UTF_8), markdown);
            } catch (IOException ignored) {
            }
        }
        return new Written(List.of(), Docs.NONE);
    }

    /**
     * A readme and its docs pages, by file name, read into lines and the links between them. Pages
     * come in the order the readme first links them, then the rest by name.
     */
    public static Docs docsOf(String readme, Map<String, String> pages) {
        return read(readme, pages).docs();
    }

    private static Written read(String readme, Map<String, String> markdown) {
        Parsed front = parse(readme);
        java.util.Set<String> files = markdown.keySet();
        Map<Integer, List<String>> readmeLinks = links(front, "", files);
        List<String> order = new ArrayList<>();
        for (int i = 0; i < front.lines().size(); i++) {
            for (String file : readmeLinks.getOrDefault(i, List.of())) {
                if (!order.contains(file)) order.add(file);
            }
        }
        for (String file : new java.util.TreeSet<>(files)) {
            if (!order.contains(file)) order.add(file);
        }
        List<Page> pages = new ArrayList<>();
        for (String file : order) {
            Parsed parsed = parse(markdown.get(file));
            String title = file.substring(0, file.length() - ".md".length());
            for (Line line : parsed.lines()) {
                if (line.kind() == Kind.HEADING && line.level() == 1) { title = line.text(); break; }
            }
            pages.add(new Page(file, title, parsed.lines(), links(parsed, "docs/", files)));
        }
        return new Written(front.lines(), new Docs(readmeLinks, List.copyOf(pages)));
    }

    /** Each line's links that land on the readme or one of the pages, by line. */
    private static Map<Integer, List<String>> links(Parsed parsed, String folder, java.util.Set<String> files) {
        Map<Integer, List<String>> out = new HashMap<>();
        for (int i = 0; i < parsed.lines().size(); i++) {
            List<String> pages = new ArrayList<>();
            for (String target : parsed.targets().get(i)) {
                String page = pageOf(folder, target, files);
                if (page != null && !pages.contains(page)) pages.add(page);
            }
            if (!pages.isEmpty()) out.put(i, List.copyOf(pages));
        }
        return Map.copyOf(out);
    }

    /**
     * The page a link from a file in {@code folder} lands on: a docs page's file name, or
     * {@link #FRONT_PAGE} for the readme. Null for anything else: the web, a picture, a file the jar
     * does not carry.
     */
    static @Nullable String pageOf(String folder, String target, java.util.Set<String> files) {
        String path = target.strip();
        int cut = path.indexOf('#');
        if (cut >= 0) path = path.substring(0, cut);
        cut = path.indexOf('?');
        if (cut >= 0) path = path.substring(0, cut);
        if (path.isEmpty() || path.contains(":") || path.startsWith("/")) return null;
        List<String> parts = new ArrayList<>(List.of(folder.split("/")));
        parts.removeIf(String::isEmpty);
        for (String part : path.split("/")) {
            if (part.isEmpty() || part.equals(".")) continue;
            if (part.equals("..")) {
                if (parts.isEmpty()) return null;
                parts.remove(parts.size() - 1);
            } else {
                parts.add(part);
            }
        }
        if (parts.size() == 1 && parts.get(0).equalsIgnoreCase("README.md")) return FRONT_PAGE;
        if (parts.size() == 2 && parts.get(0).equals("docs") && files.contains(parts.get(1))) return parts.get(1);
        return null;
    }

    /** Images and raw HTML are dropped; a table becomes a list of its rows. */
    public static List<Line> flatten(String markdown) {
        return parse(markdown).lines();
    }

    /** Lines, and beside each the targets of the links its text was read from. */
    private record Parsed(List<Line> lines, List<List<String>> targets) {}

    /** Lines kept with the link targets read since the last one, so each line owns the links in its own text. */
    private static final class Lines {
        final List<Line> lines = new ArrayList<>();
        final List<List<String>> targets = new ArrayList<>();
        final List<String> seen = new ArrayList<>();

        void add(Line line) {
            lines.add(line);
            targets.add(List.copyOf(seen));
            seen.clear();
        }

        void removeLast() {
            lines.remove(lines.size() - 1);
            targets.remove(targets.size() - 1);
        }

        boolean isEmpty() {
            return lines.isEmpty();
        }

        String inline(String text) {
            java.util.regex.Matcher link = LINK.matcher(text);
            while (link.find()) seen.add(link.group(2));
            return ModCatalog.inline(text);
        }
    }

    private static final java.util.regex.Pattern LINK = java.util.regex.Pattern.compile("\\[([^\\]]+)\\]\\(([^)]*)\\)");

    private static Parsed parse(String markdown) {
        Lines out = new Lines();
        StringBuilder paragraph = new StringBuilder();
        boolean fenced = false;
        boolean quoting = false;
        boolean tableRow = false;
        Runnable flush = () -> {
            if (paragraph.length() > 0) {
                out.add(new Line(Kind.TEXT, paragraph.toString()));
                paragraph.setLength(0);
            }
        };
        for (String raw : markdown.split("\r?\n")) {
            String line = raw.strip();
            if (line.startsWith("```")) {
                flush.run();
                fenced = !fenced;
                continue;
            }
            if (fenced) {
                out.add(new Line(Kind.CODE, raw.stripTrailing().replace("\t", "    ")));
                continue;
            }
            if (line.startsWith("![") || line.startsWith("<")) continue;
            if (!line.startsWith("|")) tableRow = false;
            if (line.isEmpty()) {
                flush.run();
                quoting = false;
                continue;
            }
            if (line.startsWith("#")) {
                flush.run();
                int depth = 0;
                while (depth < line.length() && line.charAt(depth) == '#') depth++;
                out.add(new Line(Kind.HEADING, depth, out.inline(line.substring(depth).strip())));
                continue;
            }
            if (line.matches("^([-*_])\\s*(\\1\\s*){2,}$")) {
                flush.run();
                out.add(new Line(Kind.RULE, ""));
                continue;
            }
            if (line.startsWith("|")) {
                flush.run();
                if (line.matches("^\\|?\\s*:?-+:?\\s*(\\|\\s*:?-+:?\\s*)*\\|?$")) {
                    // Rows are read as a list, so the header row goes with the rule under it.
                    if (tableRow && !out.isEmpty()) out.removeLast();
                    continue;
                }
                tableRow = true;
                List<String> cells = new ArrayList<>();
                for (String cell : line.substring(1, line.endsWith("|") ? line.length() - 1 : line.length()).split("\\|")) {
                    String text = out.inline(cell.strip());
                    if (!text.isEmpty()) cells.add(text);
                }
                if (!cells.isEmpty()) out.add(new Line(Kind.BULLET, 0, String.join("  \u00b7  ", cells)));
                continue;
            }
            if (line.startsWith(">")) {
                if (!quoting) flush.run();
                quoting = true;
                String text = out.inline(line.substring(1).strip());
                if (text.isEmpty()) {
                    flushQuote(out, paragraph);
                    continue;
                }
                if (paragraph.length() > 0) paragraph.append(' ');
                paragraph.append(text);
                continue;
            }
            if (quoting) {
                flushQuote(out, paragraph);
                quoting = false;
            }
            int indent = raw.length() - raw.stripLeading().length();
            if (line.startsWith("- ") || line.startsWith("* ") || line.startsWith("+ ")) {
                flush.run();
                out.add(new Line(Kind.BULLET, indent / 2, out.inline(line.substring(2).strip())));
                continue;
            }
            if (line.matches("^\\d+[.)]\\s+.*")) {
                flush.run();
                int dot = line.indexOf(' ');
                out.add(new Line(Kind.NUMBERED, indent / 2, line.substring(0, dot).replace(')', '.') + " " + out.inline(line.substring(dot).strip())));
                continue;
            }
            if (paragraph.length() > 0) paragraph.append(' ');
            paragraph.append(out.inline(line));
        }
        if (quoting) flushQuote(out, paragraph);
        flush.run();
        return withoutEmptyHeadings(out);
    }

    /** Drops a heading whose section held only images or HTML. */
    private static Parsed withoutEmptyHeadings(Lines lines) {
        List<Line> out = new ArrayList<>(lines.lines);
        List<List<String>> targets = new ArrayList<>(lines.targets);
        boolean changed = true;
        while (changed) {
            changed = false;
            for (int i = 0; i < out.size(); i++) {
                Line line = out.get(i);
                if (line.kind() != Kind.HEADING) continue;
                Line next = i + 1 < out.size() ? out.get(i + 1) : null;
                if (next == null || next.kind() == Kind.HEADING && next.level() <= line.level()) {
                    out.remove(i);
                    targets.remove(i);
                    changed = true;
                    break;
                }
            }
        }
        return new Parsed(out, targets);
    }

    private static void flushQuote(Lines out, StringBuilder paragraph) {
        if (paragraph.length() > 0) {
            out.add(new Line(Kind.QUOTE, paragraph.toString()));
            paragraph.setLength(0);
        }
    }

    private static String inline(String text) {
        return text
            .replaceAll("\\[([^\\]]+)\\]\\([^)]*\\)", "$1")
            .replaceAll("\\*\\*([^*]+)\\*\\*", "$1")
            .replaceAll("`([^`]+)`", "$1")
            .replaceAll("(?<![\\w])_([^_]+)_(?![\\w])", "$1");
    }
}
