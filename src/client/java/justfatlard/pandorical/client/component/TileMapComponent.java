package justfatlard.pandorical.client.component;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import justfatlard.pandorical.Pandorical;
import justfatlard.pandorical.api.ComponentType;
import justfatlard.pandorical.api.TileMapMarks;
import justfatlard.pandorical.client.render.PixelTexture;
import justfatlard.pandorical.client.screen.HeldInput;
import justfatlard.pandorical.protocol.ComponentDef;
import justfatlard.pandorical.protocol.MapTileS2C;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import org.joml.Matrix3x2fStack;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;

/** See {@link ComponentType#TILE_MAP}. */
public class TileMapComponent extends AbstractComponent implements KeyboardFocusable {
    /** The colour of a map nothing is drawn on yet. */
    private static final int PAPER = 0xFFD6BE96;
    private static final int BAR = 0xA0101010;
    private static final int LABEL_BACK = 0x90000000;
    private static final int BAR_HEIGHT = 16;
    private static final int BUTTON = 20;
    private static final int MARGIN = 6;
    /** Interface pixels a second under a held key. */
    private static final double STEER_SPEED = 360;

    /** Pictures held beyond the ones in view, a megabyte of graphics memory each at 512 a side. */
    private static final int KEPT = 64;
    private static final int MOST_IN_ONE_ASKING = 40;
    private static final long ASK_AGAIN_MS = 10_000;
    private static final int LARGEST_SIDE = 1024;
    /** Levels looked through for something to draw while a picture is on its way. */
    private static final int STAND_IN_LEVELS = 6;

    private static final Identifier BUTTON_SPRITE = Identifier.withDefaultNamespace("widget/button");
    private static final Identifier BUTTON_LIT_SPRITE = Identifier.withDefaultNamespace("widget/button_highlighted");
    private static final Identifier BUTTON_OFF_SPRITE = Identifier.withDefaultNamespace("widget/button_disabled");

    private static int made;

    private record Tile(int level, int x, int y) {}

    /** A picture that came: null for one with nothing on it. */
    private record Picture(PixelTexture texture) {}

    private record Box(int x0, int y0, int x1, int y1) {
        boolean meets(Box other) {
            return x0 < other.x1 && other.x0 < x1 && y0 < other.y1 && other.y0 < y1;
        }

        boolean holds(double x, double y) {
            return x >= x0 && x < x1 && y >= y0 && y < y1;
        }
    }

    private final int instance = made++;
    private final TileMapView view = new TileMapView();
    private final Map<Tile, Picture> pictures = new LinkedHashMap<>(64, 0.75F, true);
    private final Map<Tile, Long> asked = new HashMap<>();
    /** Counts the pictures taken for each tile, so one read slowly never replaces a newer one. */
    private final Map<Tile, Integer> taken = new HashMap<>();
    private final Map<String, List<TileMapMarks.Mark>> marks = new TreeMap<>();

    private String of = "";
    private int side = 512;
    private int levels;
    private int uploads;
    private boolean gone;

    private boolean dragging;
    private double lastMouseX, lastMouseY;
    private long lastFrame;
    /** A direction pressed here, not into the chat bar, which gets its keys first. */
    private boolean steering;
    private boolean usedFed;

    @Override
    public void init(ComponentDef def, ComponentContext context) {
        if ("true".equals(def.props().get(ComponentType.PROP_TILE_MAP_FILL))) {
            var window = context.minecraft().getWindow();
            def = new ComponentDef(def.id(), def.type(), 0, 0, window.getGuiScaledWidth(), window.getGuiScaledHeight(),
                def.props(), def.children());
        }
        super.init(def, context);
        readProps();
        readMarks(props);
        view.centre(parseFloat(ComponentType.PROP_TILE_MAP_X, 0), parseFloat(ComponentType.PROP_TILE_MAP_Z, 0));
        HeldInput.reading(this, visible);
    }

    @Override
    public void updateProps(Map<String, String> changedProps) {
        super.updateProps(changedProps);
        String was = of;
        readProps();
        readMarks(changedProps);
        if (!was.equals(of)) dropAll();
    }

    private void readProps() {
        of = parseString(ComponentType.PROP_TILE_MAP_OF, "");
        side = Math.clamp(parseInt(ComponentType.PROP_TILE_MAP_SIDE, 512), 16, LARGEST_SIDE);
        levels = Math.clamp(parseInt(ComponentType.PROP_TILE_MAP_LEVELS, 0), 0, 22);
        view.reach(levels);
    }

    private void readMarks(Map<String, String> from) {
        from.forEach((key, value) -> {
            if (key.startsWith(ComponentType.PROP_TILE_MAP_MARKS)) marks.put(key, TileMapMarks.decode(value));
        });
    }

    /** A picture from the server, on the client thread. Read on another, as one takes several milliseconds. */
    public void take(MapTileS2C payload) {
        Tile tile = new Tile(payload.level(), payload.x(), payload.y());
        // One neither asked for nor held is a change to a picture since let go
        if (gone || asked.remove(tile) == null && !pictures.containsKey(tile)) return;
        int turn = taken.merge(tile, 1, Integer::sum);
        if (payload.png().length == 0) {
            put(tile, new Picture(null));
            return;
        }
        // Held as asked for until it is read, so it is not asked for again meanwhile
        asked.put(tile, Util.getMillis());
        CompletableFuture.supplyAsync(() -> read(payload.png(), side), Util.backgroundExecutor())
            .whenCompleteAsync((image, failed) -> {
                if (gone || taken.getOrDefault(tile, 0) != turn) {
                    if (image != null) image.close();
                    return;
                }
                asked.remove(tile);
                if (image == null) {
                    if (failed != null) Pandorical.LOGGER.warn("A map picture at {} could not be read", tile, failed);
                    put(tile, new Picture(null));
                    return;
                }
                PixelTexture texture = PixelTexture.of(Identifier.fromNamespaceAndPath("pandorical",
                    "tile_map/" + instance + "/" + uploads++), image);
                texture.upload();
                put(tile, new Picture(texture));
            }, Minecraft.getInstance());
    }

    private static NativeImage read(byte[] png, int side) {
        // The size is in the header, and is checked before anything is unpacked
        if (png.length < 24) throw new IllegalArgumentException("not a picture");
        ByteBuffer header = ByteBuffer.wrap(png);
        if (header.getInt(16) != side || header.getInt(20) != side) {
            throw new IllegalArgumentException(header.getInt(16) + " by " + header.getInt(20) + ", not " + side + " a side");
        }
        try {
            return NativeImage.read(png);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private void put(Tile tile, Picture picture) {
        free(pictures.put(tile, picture));
    }

    private static void free(Picture picture) {
        if (picture != null && picture.texture() != null) picture.texture().close();
    }

    private void dropAll() {
        pictures.values().forEach(TileMapComponent::free);
        pictures.clear();
        asked.clear();
        // Kept, and moved on, so a picture still being read for what was shown before is thrown away
        taken.replaceAll((tile, turn) -> turn + 1);
    }

    /** The pictures of a level that reach into the map as it is drawn, those nearest the middle first. */
    private List<Tile> inView(int level) {
        double blocks = side * Math.pow(2, level);
        double halfX = width / 2.0 / view.target(), halfZ = height / 2.0 / view.target();
        int x0 = (int) Math.floor((view.x - halfX) / blocks), x1 = (int) Math.floor((view.x + halfX) / blocks);
        int y0 = (int) Math.floor((view.z - halfZ) / blocks), y1 = (int) Math.floor((view.z + halfZ) / blocks);
        List<Tile> out = new ArrayList<>();
        for (int y = y0; y <= y1; y++) for (int x = x0; x <= x1; x++) out.add(new Tile(level, x, y));
        out.sort(Comparator.comparingDouble(t -> Math.hypot((t.x() + 0.5) * blocks - view.x, (t.y() + 0.5) * blocks - view.z)));
        return out;
    }

    @Override
    public void tick() {
        super.tick();
        boolean use = HeldInput.isFed(HeldInput.Hold.USE);
        if (use && !usedFed) toSelf();
        usedFed = use;

        List<Tile> wanted = inView(view.level());
        long now = Util.getMillis();
        StringBuilder want = new StringBuilder();
        int count = 0;
        for (Tile tile : wanted) {
            // Got, so it is among the last let go
            if (pictures.get(tile) != null) continue;
            Long when = asked.get(tile);
            if (when != null && now - when < ASK_AGAIN_MS) continue;
            if (count++ == MOST_IN_ONE_ASKING) break;
            asked.put(tile, now);
            if (!want.isEmpty()) want.append(',');
            want.append(tile.level()).append('/').append(tile.x()).append('/').append(tile.y());
        }
        if (!want.isEmpty()) context.sendAction().accept(id, Map.of(ComponentType.TILE_MAP_WANT, want.toString()));
        asked.values().removeIf(when -> now - when > ASK_AGAIN_MS * 2);
        letGo(wanted);
    }

    private void letGo(List<Tile> wanted) {
        int keep = KEPT + wanted.size();
        if (pictures.size() <= keep) return;
        Set<Tile> needed = new HashSet<>(wanted);
        Iterator<Map.Entry<Tile, Picture>> oldest = pictures.entrySet().iterator();
        while (pictures.size() > keep && oldest.hasNext()) {
            Map.Entry<Tile, Picture> entry = oldest.next();
            if (needed.contains(entry.getKey())) continue;
            free(entry.getValue());
            taken.remove(entry.getKey());
            oldest.remove();
        }
    }

    private boolean showsSelf() {
        return parseBool(ComponentType.PROP_TILE_MAP_SELF, false) && context.minecraft().player != null;
    }

    private void toSelf() {
        if (showsSelf()) view.centre(context.minecraft().player.getX(), context.minecraft().player.getZ());
    }

    // --- Drawing ---

    @Override
    public void render(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        long now = Util.getMillis();
        double seconds = lastFrame == 0 ? 0 : Math.min(0.1, (now - lastFrame) / 1000.0);
        lastFrame = now;
        move(mouseX, mouseY, seconds);
        view.ease(seconds);

        graphics.enableScissor(x, y, x + width, y + height);
        graphics.fill(x, y, x + width, y + height, PAPER);
        // Snapped to the window's own pixels, so pictures meet without a seam and do not shimmer as they move
        double pixel = 1.0 / Math.max(1, context.minecraft().getWindow().getGuiScale());
        double left = Math.round((x + width / 2.0 - view.x * view.scale) / pixel) * pixel;
        double top = Math.round((y + height / 2.0 - view.z * view.scale) / pixel) * pixel;
        for (Tile tile : inView(view.level())) {
            if (!drawPicture(graphics, tile, left, top)) drawStandIn(graphics, tile, left, top);
        }
        graphics.nextStratum();
        drawMarks(graphics, left, top, mouseX, mouseY, delta);
        graphics.nextStratum();
        drawControls(graphics, mouseX, mouseY);
        graphics.disableScissor();
    }

    private void move(int mouseX, int mouseY, double seconds) {
        if (dragging) {
            view.drag(mouseX - lastMouseX, mouseY - lastMouseY);
            lastMouseX = mouseX;
            lastMouseY = mouseY;
        }
        int dx = held(HeldInput.Hold.RIGHT) - held(HeldInput.Hold.LEFT), dy = held(HeldInput.Hold.DOWN) - held(HeldInput.Hold.UP);
        if (steering && !HeldInput.isHeld(HeldInput.Hold.LEFT) && !HeldInput.isHeld(HeldInput.Hold.RIGHT)
            && !HeldInput.isHeld(HeldInput.Hold.UP) && !HeldInput.isHeld(HeldInput.Hold.DOWN)) steering = false;
        if (dx != 0 || dy != 0) view.drag(-dx * STEER_SPEED * seconds, -dy * STEER_SPEED * seconds);
    }

    private int held(HeldInput.Hold hold) {
        return (steering ? HeldInput.isHeld(hold) : HeldInput.isFed(hold)) ? 1 : 0;
    }

    /** Whether this picture has come; one with nothing on it has, and draws nothing. */
    private boolean drawPicture(GuiGraphicsExtractor graphics, Tile tile, double left, double top) {
        Picture picture = pictures.get(tile);
        if (picture == null) return false;
        blit(graphics, picture, tile, left, top, 0, 0, side);
        return true;
    }

    /** What is already here of the same land from further out, or closer in, until the picture itself comes. */
    private void drawStandIn(GuiGraphicsExtractor graphics, Tile tile, double left, double top) {
        for (int up = 1; up <= STAND_IN_LEVELS && tile.level() + up <= levels && side >> up > 0; up++) {
            Picture above = pictures.get(new Tile(tile.level() + up, tile.x() >> up, tile.y() >> up));
            if (above == null) continue;
            int part = side >> up, within = (1 << up) - 1;
            blit(graphics, above, tile, left, top, (tile.x() & within) * part, (tile.y() & within) * part, part);
            return;
        }
        if (tile.level() == 0) return;
        for (int i = 0; i < 4; i++) {
            Tile below = new Tile(tile.level() - 1, tile.x() * 2 + (i & 1), tile.y() * 2 + (i >> 1));
            Picture picture = pictures.get(below);
            if (picture != null) blit(graphics, picture, below, left, top, 0, 0, side);
        }
    }

    private void blit(GuiGraphicsExtractor graphics, Picture picture, Tile over, double left, double top, int u, int v, int part) {
        if (picture.texture() == null) return;
        double blocks = side * Math.pow(2, over.level());
        float size = (float) (blocks * view.scale / side);
        Matrix3x2fStack pose = graphics.pose();
        pose.pushMatrix();
        pose.translate((float) (left + over.x() * blocks * view.scale), (float) (top + over.y() * blocks * view.scale));
        pose.scale(size, size);
        graphics.blit(GuiPipeline.TEXTURED, picture.texture().id(), 0, 0, u, v, side, side, part, part, side, side);
        pose.popMatrix();
    }

    private void drawMarks(GuiGraphicsExtractor graphics, double left, double top, int mouseX, int mouseY, float delta) {
        Minecraft minecraft = context.minecraft();
        Font font = context.font();
        List<Box> names = new ArrayList<>();
        Component under = null;
        for (List<TileMapMarks.Mark> kind : marks.values()) {
            for (TileMapMarks.Mark mark : kind) {
                int sx = (int) Math.floor(left + (mark.x() + 0.5) * view.scale), sy = (int) Math.floor(top + (mark.z() + 0.5) * view.scale);
                if (sx < x - 80 || sx > x + width + 80 || sy < y - 20 || sy > y + height + 20) continue;
                drawMark(graphics, minecraft, mark, sx, sy);
                if (mark.label().isEmpty()) continue;
                int wide = font.width(mark.label());
                Box name = new Box(sx - wide / 2 - 2, sy + 6, sx - wide / 2 + wide + 1, sy + 17);
                if (names.stream().anyMatch(name::meets)) {
                    // No room to write it, so it shows under the pointer
                    if (new Box(sx - 6, sy - 6, sx + 6, sy + 6).holds(mouseX, mouseY)) under = Component.literal(mark.label());
                    continue;
                }
                names.add(name);
                graphics.fill(name.x0(), name.y0(), name.x1(), name.y1(), LABEL_BACK);
                graphics.text(font, mark.label(), name.x0() + 2, name.y0() + 2, 0xFFFFFFFF, true);
            }
        }
        if (showsSelf()) {
            var player = minecraft.player;
            graphics.nextStratum();
            TextureAtlasSprite arrow = MapComponent.mapSprite(minecraft, Identifier.withDefaultNamespace("player"));
            double px = left + net.minecraft.util.Mth.lerp(delta, player.xo, player.getX()) * view.scale;
            double pz = top + net.minecraft.util.Mth.lerp(delta, player.zo, player.getZ()) * view.scale;
            if (arrow != null) {
                Matrix3x2fStack pose = graphics.pose();
                pose.pushMatrix();
                pose.translate((float) px, (float) pz);
                // The arrow is drawn pointing up, which is north, and a yaw of 0 is south
                pose.rotate((float) Math.toRadians(player.getYRot() + 180));
                graphics.blitSprite(GuiPipeline.TEXTURED, arrow, -5, -5, 10, 10);
                pose.popMatrix();
            }
        }
        if (under != null && !dragging && !overControls(mouseX, mouseY)) graphics.setTooltipForNextFrame(context.font(), under, mouseX, mouseY);
    }

    private static void drawMark(GuiGraphicsExtractor graphics, Minecraft minecraft, TileMapMarks.Mark mark, int sx, int sy) {
        if (mark.player() != null) {
            graphics.fill(sx - 5, sy - 5, sx + 5, sy + 5, 0xFF000000);
            PlayerFaceExtractor.extractRenderState(graphics, PlayerFaceComponent.skinOf(minecraft, mark.player()), sx - 4, sy - 4, 8);
            return;
        }
        Identifier icon = mark.icon().isEmpty() ? null : Identifier.tryParse(mark.icon());
        TextureAtlasSprite sprite = icon == null ? null : MapComponent.mapSprite(minecraft, icon);
        if (sprite == null) MapComponent.diamond(graphics, sx, sy, mark.color());
        else graphics.blitSprite(GuiPipeline.TEXTURED, sprite, sx - 5, sy - 5, 10, 10);
    }

    // --- Its own buttons ---

    private Box closer() {
        return new Box(x + width - MARGIN - BUTTON, y + height - MARGIN - BUTTON * 2 - 2, x + width - MARGIN, y + height - MARGIN - BUTTON - 2);
    }

    private Box further() {
        return new Box(x + width - MARGIN - BUTTON, y + height - MARGIN - BUTTON, x + width - MARGIN, y + height - MARGIN);
    }

    private Box onMe() {
        int wide = context.font().width(ON_ME) + 16;
        return new Box(x + MARGIN, y + height - MARGIN - BUTTON, x + MARGIN + wide, y + height - MARGIN);
    }

    private static final Component ON_ME = Component.translatable("pandorical.tile_map.on_me");

    private boolean overControls(double mouseX, double mouseY) {
        return mouseY < y + BAR_HEIGHT || closer().holds(mouseX, mouseY) || further().holds(mouseX, mouseY)
            || showsSelf() && onMe().holds(mouseX, mouseY);
    }

    private void drawControls(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        Font font = context.font();
        graphics.fill(x, y, x + width, y + BAR_HEIGHT, BAR);
        graphics.text(font, parseString(ComponentType.PROP_TILE_MAP_TITLE, ""), x + MARGIN, y + 4, 0xFFFFFFFF, true);
        boolean pointed = mouseX >= x && mouseX < x + width && mouseY >= y + BAR_HEIGHT && mouseY < y + height
            && !HeldInput.isFed(HeldInput.Hold.USE);
        double overX = pointed ? mouseX - x - width / 2.0 : 0, overY = pointed ? mouseY - y - height / 2.0 : 0;
        String at = "X " + (long) Math.floor(view.x + overX / view.scale) + "  Z " + (long) Math.floor(view.z + overY / view.scale);
        graphics.text(font, at, x + width - MARGIN - font.width(at), y + 4, 0xFFFFFFFF, true);

        drawButton(graphics, closer(), Component.literal("+"), view.canZoom(1), mouseX, mouseY);
        drawButton(graphics, further(), Component.literal("-"), view.canZoom(-1), mouseX, mouseY);
        if (showsSelf()) drawButton(graphics, onMe(), ON_ME, true, mouseX, mouseY);
    }

    private void drawButton(GuiGraphicsExtractor graphics, Box box, Component text, boolean on, int mouseX, int mouseY) {
        Identifier sprite = !on ? BUTTON_OFF_SPRITE : box.holds(mouseX, mouseY) ? BUTTON_LIT_SPRITE : BUTTON_SPRITE;
        graphics.blitSprite(GuiPipeline.TEXTURED, sprite, box.x0(), box.y0(), box.x1() - box.x0(), box.y1() - box.y0());
        graphics.centeredText(context.font(), text, (box.x0() + box.x1()) / 2, box.y0() + 6, on ? 0xFFFFFFFF : 0xFFA0A0A0);
    }

    private void zoom(int by, double aboutX, double aboutY) {
        if (view.canZoom(by)) view.zoom(by, aboutX, aboutY);
    }

    // --- Hands ---

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (!isMouseOver(mouseX, mouseY) || button != InputConstants.MOUSE_BUTTON_LEFT) return false;
        if (closer().holds(mouseX, mouseY)) return press(() -> zoom(1, 0, 0));
        if (further().holds(mouseX, mouseY)) return press(() -> zoom(-1, 0, 0));
        if (showsSelf() && onMe().holds(mouseX, mouseY)) return press(this::toSelf);
        if (mouseY < y + BAR_HEIGHT) return true;
        dragging = true;
        lastMouseX = (int) mouseX;
        lastMouseY = (int) mouseY;
        return true;
    }

    private boolean press(Runnable does) {
        AbstractWidget.playButtonClickSound(context.minecraft().getSoundManager());
        does.run();
        return true;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (!dragging || button != InputConstants.MOUSE_BUTTON_LEFT) return false;
        dragging = false;
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        if (!isMouseOver(mouseX, mouseY) || amount == 0) return false;
        zoom(amount > 0 ? 1 : -1, mouseX - x - width / 2.0, mouseY - y - height / 2.0);
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == InputConstants.KEY_EQUALS || keyCode == InputConstants.KEY_ADD) {
            zoom(1, 0, 0);
            return true;
        }
        if (keyCode == InputConstants.KEY_MINUS) {
            zoom(-1, 0, 0);
            return true;
        }
        if (keyCode == InputConstants.KEY_SPACE) {
            toSelf();
            return true;
        }
        for (HeldInput.Hold way : List.of(HeldInput.Hold.UP, HeldInput.Hold.DOWN, HeldInput.Hold.LEFT, HeldInput.Hold.RIGHT)) {
            if (HeldInput.isHeld(way) && HeldInput.counts(keyCode)) {
                steering = true;
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean focusedKeyPressed(int key, int scanCode, int modifiers) {
        return keyPressed(key, scanCode, modifiers);
    }

    @Override
    public Component spokenName() {
        String title = parseString(ComponentType.PROP_TILE_MAP_TITLE, "");
        return title.isEmpty() ? Component.translatable("pandorical.tile_map.narration") : Component.literal(title);
    }

    @Override
    public void narrateUsage(NarrationElementOutput output) {
        output.add(NarratedElementType.USAGE, Component.translatable("pandorical.tile_map.usage"));
    }

    @Override
    public boolean isNavigable() {
        return true;
    }

    @Override
    public void removed() {
        gone = true;
        HeldInput.reading(this, false);
        dropAll();
    }

    /** Where it was looking; its pictures are asked for again, having been let go with the old one. */
    @Override
    public void carryOverFrom(PandoricalComponent previous) {
        super.carryOverFrom(previous);
        view.copy(((TileMapComponent) previous).view);
    }

    // --- For a test to ask ---

    public double centreX() { return view.x; }
    public double centreZ() { return view.z; }
    public double blockSize() { return view.scale; }
    public int picturesHeld() { return (int) pictures.values().stream().filter(picture -> picture.texture() != null).count(); }
    public int picturesAnswered() { return pictures.size(); }
    public List<TileMapMarks.Mark> marksHeld() { return marks.values().stream().flatMap(List::stream).toList(); }
}
