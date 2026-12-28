package justfatlard.pandorical.client.component;

import justfatlard.pandorical.api.ComponentType;
import justfatlard.pandorical.protocol.ComponentDef;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.state.MapRenderState;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import org.joml.Matrix3x2fStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.client.gui.GuiPipeline;
/** A map as a north-up HUD minimap. The {@code rotate} prop means the player holds a compass. */
public class MapComponent extends AbstractComponent {
    private static final float MAP_PIXELS = 128.0f;

    /** Vanilla's frame, margin and unexplored-area checkerboard in one texture. */
    private static final Identifier CHECKERBOARD_TEXTURE =
        Identifier.fromNamespaceAndPath("minecraft", "textures/map/map_background_checkerboard.png");

    // Vanilla's in-hand map background spans (-7,-7)..(135,135) around the 128px map.
    private static final float BORDER_TOTAL_MAP_PX = 7.0f;

    /** Vanilla stores decoration facing in sixteenths of a turn. */
    private static final float DEGREES_PER_ROT_STEP = 360.0f / 16.0f;

    private final MapRenderState renderState = new MapRenderState();
    private int mapIdValue = -1;
    private boolean compass = false;
    private double compassTargetX = Double.NaN;
    private double compassTargetZ = Double.NaN;
    // Server-computed: the client does not know the map's centre.
    private byte selfDecX = 0;
    private byte selfDecY = 0;
    private int compassDecX = 0;
    private int compassDecY = 0;
    /** The map pixel at the frame's top left corner, or null to work it out from the zoom. */
    private float[] view;
    /** Another map, its top left corner {@code x, z} map pixels from this one's. */
    private record Sheet(MapId id, float x, float z, MapRenderState state) {}

    private List<Sheet> sheets = List.of();
    /** {@code fromX}, {@code fromZ}: where it glides from, its own place when it does not glide. */
    private record Dot(int decX, int decZ, int color, boolean person, String key, float fromX, float fromZ) {}

    private List<Dot> dots = List.of();
    /** A place marked on the map: drawn as {@code icon}, a map decoration sprite, or as a square when null. */
    private record Marker(int decX, int decZ, int color, Identifier icon) {}

    private List<Marker> markers = List.of();
    /** Client ticks since {@link #dots} last changed, for the glide from each dot's {@code from}. */
    private int dotTicks;
    private float zoom = 1.0f;
    private boolean showCoords = true;
    private boolean showHostile = true;
    private boolean showPassive = true;
    private Identifier needleTexture = null;
    private boolean compassOffMap = false;

    @Override
    public void init(ComponentDef def, ComponentContext context) {
        super.init(def, context);
        parseProps();
        dots = parseDots(Map.of());
    }

    @Override
    public void updateProps(Map<String, String> changedProps) {
        boolean dotsChanged = changedProps.containsKey(ComponentType.PROP_MAP_DOTS)
            || changedProps.containsKey(ComponentType.PROP_MAP_DOT_KEYS);
        List<Dot> was = dots;
        float blend = dotBlend(0f);
        super.updateProps(changedProps);
        parseProps();
        if (!dotsChanged) return;
        Map<String, float[]> drawn = new HashMap<>();
        for (Dot dot : was) {
            if (!dot.key().isEmpty()) drawn.put(dot.key(), new float[] {drawnX(dot, blend), drawnZ(dot, blend)});
        }
        dots = parseDots(drawn);
        dotTicks = 0;
    }

    @Override
    public void tick() {
        super.tick();
        if (dotTicks < interpolationTicks) dotTicks++;
    }

    private float dotBlend(float partialTick) {
        return Math.min(1f, (dotTicks + partialTick) / interpolationTicks);
    }

    private static float drawnX(Dot dot, float blend) {
        return dot.fromX() + (dot.decX() - dot.fromX()) * blend;
    }

    private static float drawnZ(Dot dot, float blend) {
        return dot.fromZ() + (dot.decZ() - dot.fromZ()) * blend;
    }

    /** Where the dot with this key is drawn, in map decoration units, or null for none. */
    public float[] drawnDot(String key, float partialTick) {
        float blend = dotBlend(partialTick);
        for (Dot dot : dots) {
            if (dot.key().equals(key)) return new float[] {drawnX(dot, blend), drawnZ(dot, blend)};
        }
        return null;
    }

    private void parseProps() {
        mapIdValue = parseInt("map_id", -1);
        compass = parseBool("rotate", false);
        compassTargetX = parseCoord("compass_tx");
        compassTargetZ = parseCoord("compass_tz");
        selfDecX = parseByte("self_dec_x");
        selfDecY = parseByte("self_dec_y");
        compassDecX = parseInt("compass_dec_x", 0);
        compassDecY = parseInt("compass_dec_y", 0);
        view = parsePair(props.getOrDefault(ComponentType.PROP_MAP_VIEW, ""));
        sheets = parseSheets(props.getOrDefault(ComponentType.PROP_MAP_SHEETS, ""));
        String needle = props.getOrDefault("needle", "");
        needleTexture = needle.isEmpty() ? null : Identifier.tryParse(needle);
        compassOffMap = parseBool("compass_off_map", false);
        zoom = parseFloat("zoom", 1.0f);
        showCoords = parseBool("show_coords", true);
        showHostile = parseBool("show_hostile", true);
        showPassive = parseBool("show_passive", true);
        markers = parseMarkers(props.getOrDefault(ComponentType.PROP_MAP_MARKERS, ""));
    }

    private static float[] parsePair(String raw) {
        String[] parts = raw.split(",");
        if (parts.length != 2) return null;
        try {
            float x = Float.parseFloat(parts[0]), z = Float.parseFloat(parts[1]);
            return Float.isFinite(x) && Float.isFinite(z) ? new float[] {x, z} : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** {@code mapId,x,z} entries, semicolon-separated; one still listed keeps its render state. */
    private List<Sheet> parseSheets(String raw) {
        if (raw.isEmpty()) return List.of();
        List<Sheet> out = new ArrayList<>();
        for (String entry : raw.split(";")) {
            int comma = entry.indexOf(',');
            float[] at = comma < 0 ? null : parsePair(entry.substring(comma + 1));
            if (at == null) continue;
            try {
                MapId id = new MapId(Integer.parseInt(entry.substring(0, comma)));
                MapRenderState state = sheets.stream().filter(was -> was.id().equals(id)).map(Sheet::state)
                    .findFirst().orElseGet(MapRenderState::new);
                out.add(new Sheet(id, at[0], at[1], state));
            } catch (NumberFormatException ignored) {
            }
        }
        return out;
    }

    /** {@code decX,decZ,colorARGB,icon} entries, semicolon-separated; the icon may be empty. */
    private static List<Marker> parseMarkers(String raw) {
        if (raw.isEmpty()) return List.of();
        List<Marker> out = new ArrayList<>();
        for (String entry : raw.split(";")) {
            String[] parts = entry.split(",", 4);
            if (parts.length < 3) continue;
            try {
                Identifier icon = parts.length > 3 && !parts[3].isEmpty() ? Identifier.tryParse(parts[3]) : null;
                out.add(new Marker(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]),
                    (int) Long.parseLong(parts[2]), icon));
            } catch (NumberFormatException ignored) {
            }
        }
        return out;
    }

    /** How many markers this map was last sent, for a test to ask. */
    public int markerCount() {
        return markers.size();
    }

    /**
     * {@code decX,decZ,colorARGB,entityTypeId} entries, semicolon-separated; the type id may itself
     * hold a colon. A keyed dot drawn somewhere already glides from there.
     */
    private List<Dot> parseDots(Map<String, float[]> drawn) {
        String raw = props.getOrDefault(ComponentType.PROP_MAP_DOTS, "");
        if (raw.isEmpty()) return List.of();
        String[] keys = props.getOrDefault(ComponentType.PROP_MAP_DOT_KEYS, "").split(",", -1);
        String[] entries = raw.split(";");
        List<Dot> out = new ArrayList<>(entries.length);
        for (int i = 0; i < entries.length; i++) {
            String[] parts = entries[i].split(",", 4);
            if (parts.length < 3) continue;
            try {
                int decX = Integer.parseInt(parts[0]);
                int decZ = Integer.parseInt(parts[1]);
                String key = i < keys.length ? keys[i] : "";
                float[] from = key.isEmpty() ? null : drawn.get(key);
                out.add(new Dot(decX, decZ, Integer.parseInt(parts[2]),
                    parts.length > 3 && parts[3].equals("minecraft:player"), key,
                    from == null ? decX : from[0], from == null ? decZ : from[1]));
            } catch (NumberFormatException ignored) {
            }
        }
        return out;
    }

    /** NaN when absent or empty: no target. */
    private double parseCoord(String key) {
        String val = props.get(key);
        if (val == null || val.isEmpty()) return Double.NaN;
        try { return Double.parseDouble(val); } catch (NumberFormatException e) { return Double.NaN; }
    }

    private byte parseByte(String key) {
        String val = props.get(key);
        if (val == null || val.isEmpty()) return 0;
        try { return Byte.parseByte(val); } catch (NumberFormatException e) { return 0; }
    }

    @Override
    public void render(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        if (mapIdValue < 0) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;

        MapId mapId = new MapId(mapIdValue);
        MapItemSavedData mapData = MapItem.getSavedData(mapId, mc.level);
        if (mapData == null) return;

        mc.getMapRenderer().extractRenderState(mapId, mapData, renderState);

        // The frame stays inside the bounds, or an anchored minimap clips at the screen edge.
        int footprint = Math.min(width, height);
        int mapSize = Math.round(footprint * MAP_PIXELS / (MAP_PIXELS + 2f * BORDER_TOTAL_MAP_PX));
        int border = Math.max(1, (footprint - mapSize) / 2);
        int mapX = x + border;
        int mapY = y + border;
        float scale = mapSize / MAP_PIXELS;

        graphics.blit(GuiPipeline.TEXTURED, CHECKERBOARD_TEXTURE,
            x, y, 0.0F, 0.0F, footprint, footprint, footprint, footprint);

        withoutPlayers(renderState);

        graphics.enableScissor(mapX, mapY, mapX + mapSize, mapY + mapSize);

        float zoomScale = scale * zoom;

        int clampedSelfDecX = Math.max(-127, Math.min(127, (int) selfDecX));
        int clampedSelfDecY = Math.max(-127, Math.min(127, (int) selfDecY));

        float originX, originY;
        if (view != null) {
            originX = mapX - view[0] * zoomScale;
            originY = mapY - view[1] * zoomScale;
        } else if (zoom > 1.0f) {
            originX = mapX + mapSize / 2.0f - (clampedSelfDecX / 2.0f + 64f) * zoomScale;
            originY = mapY + mapSize / 2.0f - (clampedSelfDecY / 2.0f + 64f) * zoomScale;
        } else {
            originX = mapX;
            originY = mapY;
        }

        Matrix3x2fStack pose = graphics.pose();
        for (Sheet sheet : sheets) {
            MapItemSavedData ground = MapItem.getSavedData(sheet.id(), mc.level);
            if (ground == null) continue;
            mc.getMapRenderer().extractRenderState(sheet.id(), ground, sheet.state());
            withoutPlayers(sheet.state());
            pose.pushMatrix();
            pose.translate(originX + sheet.x() * zoomScale, originY + sheet.z() * zoomScale);
            pose.scale(zoomScale, zoomScale);
            graphics.map(sheet.state());
            pose.popMatrix();
        }

        pose.pushMatrix();
        pose.translate(originX, originY);
        pose.scale(zoomScale, zoomScale);
        graphics.map(renderState);

        // Places marked by mods, those with an icon drawn as vanilla draws a banner on a map.
        List<Marker> squares = new ArrayList<>();
        for (Marker marker : markers) {
            TextureAtlasSprite sprite = marker.icon() == null ? null : mapSprite(mc, marker.icon());
            if (sprite == null) squares.add(marker);
            else decoration(graphics, sprite, marker.decX(), marker.decZ(), 0);
        }

        // Where the compass points, as a marker of the same kind. Off the map the server has
        // moved the point to the border along its bearing, and it turns to face outward there.
        boolean hasCompassTarget = compass && !Double.isNaN(compassTargetX) && !Double.isNaN(compassTargetZ);
        if (hasCompassTarget) {
            float fromX = view == null ? 0 : clampedSelfDecX, fromZ = view == null ? 0 : clampedSelfDecY;
            float turn = compassOffMap ? (float) Math.toDegrees(Math.atan2(compassDecX - fromX, -(compassDecY - fromZ))) : 0f;
            decoration(graphics, mapSprite(mc, compassOffMap ? "target_x" : "target_point"), compassDecX, compassDecY,
                Math.round(turn / DEGREES_PER_ROT_STEP));
        }
        pose.popMatrix();

        for (Marker marker : squares) {
            int sx = Math.round(originX + (marker.decX() / 2.0f + 64f) * zoomScale);
            int sy = Math.round(originY + (marker.decZ() / 2.0f + 64f) * zoomScale);
            if (sx < mapX || sx >= mapX + mapSize || sy < mapY || sy >= mapY + mapSize) continue;
            graphics.fill(sx - 2, sy - 2, sx + 3, sy + 3, 0xE0101010);
            graphics.fill(sx - 1, sy - 1, sx + 2, sy + 2, marker.color());
        }

        float blend = dotBlend(delta);
        for (Dot dot : dots) {
            // Filtered by the server's colour. A person's is their locator bar colour, any colour.
            if (!dot.person() && !showHostile && dot.color() == 0xFFFF3333) continue;
            if (!dot.person() && !showPassive && (dot.color() == 0xFF33FF33 || dot.color() == 0xFFFFAA00)) continue;

            float decX = drawnX(dot, blend);
            float decZ = drawnZ(dot, blend);
            if (Math.abs(decX - clampedSelfDecX) <= 1 && Math.abs(decZ - clampedSelfDecY) <= 1) continue;
            int sx = Math.round(originX + (decX / 2.0f + 64f) * zoomScale);
            int sy = Math.round(originY + (decZ / 2.0f + 64f) * zoomScale);
            if (sx < mapX || sx >= mapX + mapSize || sy < mapY || sy >= mapY + mapSize) continue;
            if (dot.person()) {
                diamond(graphics, sx, sy, dot.color());
            } else {
                graphics.fill(sx, sy, sx + 2, sy + 2, dot.color());
            }
        }


        if (compass && needleTexture != null && hasCompassTarget) {
            int size = Math.max(8, mapSize / 5);
            int nx = mapX + 2;
            int ny = mapY + mapSize - size - 2;

            // From world coordinates: the decoration bytes are clamped to the map's border.
            float bearing = (float) Math.toDegrees(Math.atan2(
                compassTargetX - mc.player.getX(), -(compassTargetZ - mc.player.getZ())));
            // Relative to the player's facing: straight up is straight ahead.
            float facingFromNorth = mc.player.getYRot() + 180.0f;

            Matrix3x2fStack npose = graphics.pose();
            npose.pushMatrix();
            npose.translate(nx + size / 2.0f, ny + size / 2.0f);
            npose.rotate((float) Math.toRadians(bearing - facingFromNorth));
            npose.translate(-size / 2.0f, -size / 2.0f);
            graphics.blit(GuiPipeline.TEXTURED, needleTexture, 0, 0, 0.0F, 0.0F,
                size, size, size, size);
            npose.popMatrix();
        }

        // The wearer's own arrow goes over everything else on the map: the one mark that must never be lost.
        Matrix3x2fStack selfPose = graphics.pose();
        selfPose.pushMatrix();
        selfPose.translate(originX, originY);
        selfPose.scale(zoomScale, zoomScale);
        selfArrow(graphics, mapSprite(mc, "player"), clampedSelfDecX, clampedSelfDecY, mc.player.getYRot());
        selfPose.popMatrix();

        graphics.disableScissor();

        readout = List.of();
        if (!showCoords) return;
        float yaw = mc.player.getYRot();
        // Yaw 0 is south.
        float fromNorth = ((yaw + 180) % 360 + 360) % 360;
        String[] dirs = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
        String facing = dirs[(int)((fromNorth + 22.5f) / 45f) % 8];
        int bx = mc.player.getBlockX(), by = mc.player.getBlockY(), bz = mc.player.getBlockZ();
        // How far the compass's place is, with a compass that has one, beside which way is faced.
        String away = "";
        if (hasCompassTarget) {
            double dx = compassTargetX - mc.player.getX(), dz = compassTargetZ - mc.player.getZ();
            away = "  " + Math.round(Math.sqrt(dx * dx + dz * dz)) + "m";
        }
        // Height beyond the square map is room for the readout below it; otherwise it goes over.
        int spare = height - footprint;
        int line = mc.font.lineHeight + 1;
        boolean below = spare >= line;
        int room = below ? footprint : mapSize;

        readout = readout(mc.font, room, !away.isEmpty() && spare >= line * 2, facing, away, bx, by, bz);
        float textY = below
            ? y + footprint + 1
            : mapY + mapSize - line;
        for (String text : readout) {
            // Small enough to fit when even the shortest does not: where one is is never left out.
            float shrink = Math.min(1f, room / (float) mc.font.width(text));
            Matrix3x2fStack linePose = graphics.pose();
            linePose.pushMatrix();
            linePose.translate((below ? x : mapX) + Math.round((room - mc.font.width(text) * shrink) / 2), textY);
            linePose.scale(shrink, shrink);
            graphics.text(mc.font, text, 0, 0, 0xFFFFFFFF, true);
            linePose.popMatrix();
            textY += line;
        }
    }

    /** What the lines under the map said when they were last drawn. */
    private List<String> readout = List.of();

    public List<String> readout() {
        return readout;
    }

    /** The coordinates always, then which way is faced and how far the compass's place is: on a line of their own, or on the one line as far as they fit. */
    private static List<String> readout(Font font, int room, boolean twoLines, String facing, String away, int x, int y, int z) {
        String spaced = x + " / " + y + " / " + z, close = x + "/" + y + "/" + z;
        if (twoLines) return List.of(font.width(spaced) <= room ? spaced : close, facing + away);
        for (String text : List.of(facing + away + "  " + spaced, facing + away.replace("  ", " ") + " " + close, facing + " " + close)) {
            if (font.width(text) <= room) return List.of(text);
        }
        return List.of(close);
    }

    /**
     * The map's own markers stay for vanilla to draw, as it draws a held map's: an explorer map's X,
     * a banner, a compass mark. Only the player-type ones go, since the wearer's own marker is drawn
     * here; they are the ones not drawn on a frame either.
     */
    private static void withoutPlayers(MapRenderState state) {
        state.decorations.removeIf(dec -> !dec.renderOnFrame || dec.atlasSprite == null);
    }

    private static void selfArrow(GuiGraphicsExtractor graphics, TextureAtlasSprite sprite, int decX, int decY, float yaw) {
        decoration(graphics, sprite, decX, decY, Math.round(yaw * 16.0F / 360.0F));
    }

    /**
     * A map decoration drawn as {@link GuiGraphicsExtractor#map} draws one, in map pixels from the
     * map's corner, but on its own, so it can go over what is drawn after the map, and past its edge.
     */
    private static void decoration(GuiGraphicsExtractor graphics, TextureAtlasSprite sprite, int decX, int decY, int rot) {
        if (sprite == null) return;
        Matrix3x2fStack pose = graphics.pose();
        pose.pushMatrix();
        pose.translate(decX / 2.0F + 64.0F, decY / 2.0F + 64.0F);
        pose.rotate((float) Math.toRadians(rot * 360.0F / 16.0F));
        pose.scale(4.0F, 4.0F);
        pose.translate(-0.125F, 0.125F);
        graphics.blit(sprite.atlasLocation(), -1, 1, -1, 1, sprite.getU0(), sprite.getU1(), sprite.getV1(), sprite.getV0());
        pose.popMatrix();
    }

    /** A player: a diamond, since a locator bar colour can match a mob category's colour. */
    static void diamond(GuiGraphicsExtractor graphics, int cx, int cy, int color) {
        diamondFill(graphics, cx, cy, 3, 0xE0101010);
        diamondFill(graphics, cx, cy, 2, color);
    }

    private static void diamondFill(GuiGraphicsExtractor graphics, int cx, int cy, int r, int color) {
        for (int dy = -r; dy <= r; dy++) {
            int half = r - Math.abs(dy);
            graphics.fill(cx - half, cy + dy, cx + half + 1, cy + dy + 1, color);
        }
    }

    /** A map decoration sprite by its full id, or null where the atlas has none by that name. */
    private static TextureAtlasSprite mapSprite(Minecraft mc, Identifier id) {
        var atlas = mc.getAtlasManager().getAtlasOrThrow(AtlasIds.MAP_DECORATIONS);
        TextureAtlasSprite sprite = atlas.getSprite(id);
        return sprite == atlas.missingSprite() ? null : sprite;
    }

    /** Map decorations have their own atlas, not the GUI atlas blitSprite resolves against. */
    private static TextureAtlasSprite mapSprite(Minecraft mc, String name) {
        return mc.getAtlasManager()
            .getAtlasOrThrow(AtlasIds.MAP_DECORATIONS)
            .getSprite(Identifier.withDefaultNamespace(name));
    }
}
