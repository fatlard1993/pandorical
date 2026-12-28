package justfatlard.pandorical.api;

/**
 * Component types and prop keys.
 *
 * <p>{@code PROP_} keys are the ones a server sets on a component. Keys named for their type,
 * such as {@link #DIAL_ACTION}, are the ones a component's reports carry back to its handler.
 */
public final class ComponentType {
    private ComponentType() {}

    // --- Component types ---

    public static final String PANEL = "panel";
    public static final String BUTTON = "button";
    public static final String TEXT = "text";
    public static final String TEXT_INPUT = "text_input";
    public static final String ITEM_SLOT = "item_slot";
    public static final String ITEM_ICON = "item_icon";
    public static final String INVENTORY_GRID = "inventory_grid";
    public static final String SCROLL_PANEL = "scroll_panel";
    public static final String SPRITE = "sprite";
    public static final String MAP = "map";
    /**
     * Nearby entities as dots on a disc that turns with the player: up is where they look, the
     * centre is where they stand. The client draws it each frame from its own position and
     * heading, following each blip's entity while it can see it and falling back to the blip's
     * position when it cannot.
     *
     * <p>{@link #PROP_RADAR_BLIPS} is {@code entityId,x,y,z,colour,size} entries separated by
     * semicolons: colour an ARGB integer, size 1 to 3. A seventh field of {@code p} marks a
     * player, drawn as a diamond rather than a square. {@link #PROP_RADAR_RANGE} is the disc's
     * radius in blocks. {@link #PROP_RADAR_TARGET_X} and {@link #PROP_RADAR_TARGET_Z} mark one
     * place to head for, drawn on the rim when out of range; empty for none.
     */
    public static final String RADAR = "radar";
    public static final String PROP_RADAR_BLIPS = "blips";
    public static final String PROP_RADAR_RANGE = "range";
    public static final String PROP_RADAR_TARGET_X = "target_x";
    public static final String PROP_RADAR_TARGET_Z = "target_z";
    /** Particle-like sprites the client animates by itself. */
    public static final String PARTICLE_BURST = "particle_burst";
    /**
     * A sprite swept round its own centre by hand, within a sweep, and pushed: the mouse's
     * sideways travel or held A/D turns it, and the left button, space, W, up or enter pushes it,
     * holding it where it is. The client does the sweeping and reports the angle as it moves and
     * the push going down and up. The pointer is hidden while a dial is on screen, so nothing else
     * on that screen can rely on being clicked.
     *
     * <p>Its {@link #PROP_ROTATION} is the server's to set and is added to the hand's angle.
     */
    public static final String DIAL = "dial";
    /** Dial: the full range it sweeps through, in degrees, centred on straight up. */
    public static final String PROP_SWEEP = "sweep";
    /** Dial: how hard it trembles, 0 to 1; "true" and "false" are read as 1 and 0. */
    public static final String PROP_SHAKE = "shake";
    /** Dial: the report key saying which it is: "aim", "press" or "release". */
    public static final String DIAL_ACTION = "action";
    /** Dial: the key carrying the angle, in degrees, in every report. */
    public static final String DIAL_ANGLE = "angle";
    /**
     * A player's face with its hat layer, square, as the tab list draws it. Drawn from the skin
     * the client already has for that player, so a skin override shows here too; a player the
     * client has never heard of gets that UUID's default skin.
     */
    public static final String PLAYER_FACE = "player_face";
    /** Player face: the player's UUID. */
    public static final String PROP_PLAYER = "player";
    /**
     * One item drawn in the round, as large as its bounds hold, for looking at rather than picking
     * out. It turns slowly; dragging turns it by hand and leaves it there, and a click stops it or
     * sets it off again. Takes {@link #PROP_ITEM_ID} and {@link #PROP_ITEM_COMPONENTS} as
     * {@link #ITEM_ICON} does, which is the {@link #PROP_FALLBACK} for a client older than 15.61.
     */
    public static final String ITEM_VIEW = "item_view";
    /** Item view: "false" for one that stands still until it is turned. Default true. */
    public static final String PROP_TURNS = "turns";
    /**
     * A grid of palette-coloured cells painted by hand: drag to lay the current ink under a square
     * brush, right-click to pick the colour under the pointer. See {@link PixelCanvas} for the
     * rule, the reports and the replies. Cells are drawn square, as large as fit, centred.
     */
    public static final String PIXEL_CANVAS = "pixel_canvas";
    /** Pixel canvas: columns and rows. */
    public static final String PROP_CANVAS_COLUMNS = "columns";
    public static final String PROP_CANVAS_ROWS = "rows";
    /** Pixel canvas: comma-separated #RRGGBB or #AARRGGBB, up to {@link PixelCanvas#MAX_PALETTE}. */
    public static final String PROP_CANVAS_PALETTE = "palette";
    /** Pixel canvas: all cells, per {@link PixelCanvas#encode}; replaces the client's copy. */
    public static final String PROP_CANVAS_PIXELS = "pixels";
    /** Pixel canvas: the palette index a stroke lays down, or -1 for a canvas that cannot be painted. */
    public static final String PROP_CANVAS_INK = "ink";
    /** Pixel canvas: the brush's side, in cells. Default 1. */
    public static final String PROP_CANVAS_BRUSH = "brush";
    /**
     * Pixel canvas: {@link #CANVAS_STROKE_ROW} keeps each stroke to the row it began on, a line
     * across however the hand wanders up and down, for a grid whose rows are things, as a piano
     * roll's are; {@link #CANVAS_STROKE_FREE}, the default, goes where the hand goes.
     */
    public static final String PROP_CANVAS_STROKE = "stroke";
    public static final String CANVAS_STROKE_FREE = "free";
    public static final String CANVAS_STROKE_ROW = "row";
    /** Pixel canvas: ink left, per {@link PixelCanvas#encodeSupply}; absent means unlimited. */
    public static final String PROP_CANVAS_SUPPLY = "supply";
    /**
     * Pixel canvas: the last report the server has applied. The client folds every report up to
     * it into its copy and replays the rest on top; pixels or supply sent in the same update are
     * the state after it.
     */
    public static final String PROP_CANVAS_ACK = "ack";

    /**
     * A large map to move about in, drawn from square pictures it asks the server for as they come
     * into view: dragged or steered with the movement keys, zoomed with the wheel or the plus and
     * minus keys about the pointer. It has its own zoom buttons, and one back to the player when
     * {@link #PROP_TILE_MAP_SELF} is on. It keeps the pictures only while it is on screen.
     *
     * <p>What it wants arrives as an action holding {@link #TILE_MAP_WANT}: {@code level/x/y} entries
     * separated by commas. Answer each with {@link ScreenApi#sendTile}. At level 0 a pixel is a
     * block, and each level above covers twice the blocks across; a picture's x and y count whole
     * pictures from the origin. Only clients {@link ScreenApi#takesTiles} is true for know it, and
     * only on a screen without a container.
     */
    public static final String TILE_MAP = "tile_map";
    /** Tile map: names what the pictures are of; changing it drops them all and asks again. */
    public static final String PROP_TILE_MAP_OF = "of";
    /** Tile map: the block it opens centred on; later changes do not move it. */
    public static final String PROP_TILE_MAP_X = "centre_x";
    public static final String PROP_TILE_MAP_Z = "centre_z";
    /** Tile map: a picture's side in pixels. Default 512. */
    public static final String PROP_TILE_MAP_SIDE = "side";
    /** Tile map: how many levels there are above 0, so how far out it zooms. Default 0. */
    public static final String PROP_TILE_MAP_LEVELS = "levels";
    /** Tile map: "true" to fill the window, whatever its bounds say, and follow it as it is resized. */
    public static final String PROP_TILE_MAP_FILL = "fill";
    /** Tile map: "true" while the map is of the world the player is in, to draw their arrow on it. */
    public static final String PROP_TILE_MAP_SELF = "self";
    /** Tile map: what is written at its top left. */
    public static final String PROP_TILE_MAP_TITLE = "title";
    /**
     * Tile map: any prop beginning so holds marks, per {@link TileMapMarks}, so that one kind of mark
     * can be sent again without the rest. They are drawn in the order of their props' names, and where
     * names would overlap the earlier keeps its name and the later shows it under the pointer.
     */
    public static final String PROP_TILE_MAP_MARKS = "marks.";
    /** Tile map: the report key carrying the pictures it wants. */
    public static final String TILE_MAP_WANT = "want";

    /**
     * Nothing drawn: while it is on screen it holds the keyboard's movement and use keys for the
     * server, for a screen played rather than clicked. Up is W or the up arrow, down S or down,
     * left A or left, right D or right, and use space, E or enter. The client watches which are
     * held and reports {@link #KEYS_HELD} each time that set changes, and once more, empty, when
     * the screen closes; the server keeps the set and acts on it at its own pace. The keys it
     * holds do nothing else on that screen (E does not close it); Escape still does.
     *
     * <p>Only clients declaring {@link Capabilities#HELD_KEYS} know it.
     */
    public static final String KEYS = "keys";
    /** Keys: the report key carrying what is held, comma-separated from up, down, left, right and use. */
    public static final String KEYS_HELD = "held";

    // --- Common prop keys ---

    /**
     * The type to draw instead on a client that does not know this component's type, such as
     * {@code "panel"} under a new widget. Without one, an unknown component draws nothing and its
     * children draw as usual. Used by: every type
     */
    public static final String PROP_FALLBACK = "fallback";

    /** Background color. Accepts #RRGGBB or #AARRGGBB. Used by: panel, scroll_panel, sprite */
    public static final String PROP_BACKGROUND = "background";
    /**
     * Full texture id including extension, e.g. {@code "mymod:textures/gui/my_icon.png"},
     * stretched to the bounds. Absent or not a valid id, the sprite draws its colour fill; a valid
     * id the client has no texture for draws the missing-texture checkerboard. Used by: sprite
     */
    public static final String PROP_TEXTURE = "texture";
    /**
     * The texture's native pixel size. With both set the texture is drawn at native size and
     * clipped to the bounds, not stretched, so animating the width reveals it from the left edge.
     * Older clients stretch. Used by: sprite
     */
    public static final String PROP_TEXTURE_WIDTH = "texture_width";
    public static final String PROP_TEXTURE_HEIGHT = "texture_height";
    /**
     * Top-left of the source region of a clipped sprite, in texture pixels. Moved in step with
     * position and size it reveals from any edge: a gauge filling upward pushes
     * {@code y + (full - filled)}, {@code height = filled} and {@code texture_v = full - filled}
     * together. Older clients draw from the top left. Used by: sprite
     */
    public static final String PROP_TEXTURE_U = "texture_u";
    public static final String PROP_TEXTURE_V = "texture_v";
    /** Text color, or a sprite's fill. Accepts #RRGGBB or #AARRGGBB. Used by: text, button, particle_burst, sprite */
    public static final String PROP_COLOR = "color";

    /**
     * "true"/"false", on every component type. Hidden, a component and its children are not
     * drawn, take no click, key or scroll, and cannot be navigated to; {@link #PROP_ENABLED}
     * false still draws the button.
     */
    public static final String PROP_VISIBLE = "visible";

    // --- Geometry: every type takes x, y, width, height; the client interpolates each change ---

    /**
     * Pixels, from the parent's corner, or the screen's or overlay's for a top-level component.
     * Children move with it.
     */
    public static final String PROP_X = "x";
    /** Measured as {@link #PROP_X} is. */
    public static final String PROP_Y = "y";
    public static final String PROP_WIDTH = "width";
    public static final String PROP_HEIGHT = "height";
    /**
     * Ticks over which a changed value blends in. The default hides the gap between server
     * updates; raise it for a rare change meant to be watched.
     */
    public static final String PROP_INTERP_TICKS = "interp_ticks";
    /** Uniform scale about the centre, 1.0 for none. Used by: sprite, text */
    public static final String PROP_SCALE = "scale";
    /** Degrees about the centre. Used by: sprite, text */
    public static final String PROP_ROTATION = "rotation";
    /**
     * Degrees per tick. Set, a changed {@link #PROP_ROTATION} is not blended in over
     * {@link #PROP_INTERP_TICKS} but turned toward at this rate from wherever it is drawn, and held
     * there: send the rotation it is heading for once, not a step every tick. It turns the way the
     * numbers go, not the short way round, so 350 to 10 is 340 degrees back and 370 is 20 forward.
     * Only a client with {@link Capabilities#DECLARED_MOTION} turns; an older one blends to the
     * target as usual. Used by: sprite, text, dial
     */
    public static final String PROP_TURN_RATE = "turn_rate";

    // Panel props
    /** Border style: "beveled" (default) or "flat". */
    public static final String PROP_BORDER = "border";
    public static final String PROP_BORDER_LIGHT = "border_light";
    public static final String PROP_BORDER_DARK = "border_dark";
    public static final String PROP_BORDER_MID_LIGHT = "border_mid_light";
    public static final String PROP_BORDER_MID_DARK = "border_mid_dark";
    /** Flat border color. Only used when border="flat". */
    public static final String PROP_BORDER_COLOR = "border_color";

    // Button props
    public static final String PROP_LABEL = "label";
    /** Translatable key for button label. */
    public static final String PROP_LABEL_KEY = "label_key";
    /**
     * GUI atlas sprite drawn centred at native size instead of the label, e.g.
     * {@code "mymod:icon_sort"} for {@code assets/mymod/textures/gui/sprites/icon_sort.png}.
     * Takes precedence over {@link #PROP_LABEL}.
     */
    public static final String PROP_ICON = "icon";
    /** "true"/"false": whether the button is clickable. */
    public static final String PROP_ENABLED = "enabled";
    /** Button only: text shown beside the pointer while it rests on the button. */
    public static final String PROP_TOOLTIP = "tooltip";
    /** Translatable key for {@link #PROP_TOOLTIP}; takes precedence over it. */
    public static final String PROP_TOOLTIP_KEY = "tooltip_key";
    /** Button style: "default", "accepted" (green), or "pressed" (sunken: the choice already made). */
    public static final String PROP_STYLE = "style";

    /** Button only: "#RRGGBB" bar down the leading edge, saying what kind of action this is. */
    public static final String PROP_ACCENT = "accent";

    // Text props
    public static final String PROP_TEXT = "text";
    /** Translatable key for display text. */
    public static final String PROP_TEXT_KEY = "text_key";
    /** "true"/"false": render text with shadow. */
    public static final String PROP_SHADOW = "shadow";

    /**
     * Horizontal alignment of {@link #TEXT} within its own width: {@code "left"}
     * (the default), {@code "center"} or {@code "right"}.
     */
    public static final String PROP_ALIGN = "align";
    /** Max pixel width before wrapping. 0 = no wrap (default). */
    public static final String PROP_WRAP_WIDTH = "wrap_width";
    /** Max lines to display. 0 = unlimited (default). */
    public static final String PROP_MAX_LINES = "max_lines";

    // TextInput props
    public static final String PROP_MAX_LENGTH = "max_length";
    /** Placeholder text shown when input is empty. */
    public static final String PROP_PLACEHOLDER = "placeholder";
    /** Translatable key for placeholder. */
    public static final String PROP_PLACEHOLDER_KEY = "placeholder_key";
    public static final String PROP_VALUE = "value";
    /** "true"/"false": whether the input accepts text. */
    public static final String PROP_EDITABLE = "editable";
    /**
     * "true"/"false": give the field the keyboard, or take it away. Unfocus a field you hide, or
     * keystrokes keep landing in it. Used by: text_input
     */
    public static final String PROP_FOCUSED = "focused";
    /**
     * The id of a button on the same screen that Enter presses while the field is being typed
     * in, as a click on it would, so a form is sent from the keyboard without leaving the field.
     * Used by: text_input
     */
    public static final String PROP_SUBMITS = "submits";

    // ItemIcon props
    /** Registry ID of the item to display, e.g. "minecraft:red_shrub". */
    public static final String PROP_ITEM_ID = "item_id";
    /** Stack count to display in the decoration overlay (defaults to 1, hidden if 1). */
    public static final String PROP_ITEM_COUNT = "item_count";
    /**
     * The stack's own components, from {@link ItemIcons#components}, so it is drawn as that stack:
     * a miniature as its build, an enchanted item glinting. Empty or unreadable draws the plain item.
     * Used by: item_icon
     */
    public static final String PROP_ITEM_COMPONENTS = "item_components";

    // ItemSlot props
    public static final String PROP_SLOT_INDEX = "slot_index";
    /** "true"/"false": visual locked state. */
    public static final String PROP_LOCKED = "locked";
    /**
     * Slot border style: "beveled" (default), "flat", or "none", which draws no slot background
     * but still places the slots, items and hover highlight.
     */
    public static final String PROP_SLOT_STYLE = "slot_style";

    // InventoryGrid props
    public static final String PROP_ROWS = "rows";
    public static final String PROP_COLS = "cols";
    public static final String PROP_START_SLOT = "start_slot";
    /** Slot index above which all slots are locked. */
    public static final String PROP_LOCKED_ABOVE = "locked_above";
    /**
     * Comma-separated container slot indices to veil, drawn over the items, which stay
     * hoverable. Empty string veils nothing. Used by: inventory_grid
     */
    public static final String PROP_DIM_SLOTS = "dim_slots";

    // ScrollPanel props
    /** Current scroll position in items. */
    public static final String PROP_SCROLL_OFFSET = "scroll_offset";
    /** Height per item in pixels. */
    public static final String PROP_ITEM_HEIGHT = "item_height";
    public static final String PROP_VISIBLE_ITEMS = "visible_items";
    public static final String PROP_TOTAL_ITEMS = "total_items";
    /** "true"/"false": show scrollbar. */
    public static final String PROP_SHOW_SCROLLBAR = "show_scrollbar";

    // Map props
    /** Map ID (integer). The vanilla MapId to render. */
    public static final String PROP_MAP_ID = "map_id";
    /** "true"/"false": rotate map with player facing. Requires compass. */
    public static final String PROP_ROTATE = "rotate";
    /** Magnification of the map's centre, 1.0 for the whole map. Default 1.0. */
    public static final String PROP_MAP_ZOOM = "zoom";
    /**
     * "true"/"false": where the player is and which way they face, under the map in whatever height
     * the component has beyond its width, or over its foot without 10 pixels of that. With a compass
     * target its distance is there too, on a line of its own given 20. Default true.
     */
    public static final String PROP_MAP_SHOW_COORDS = "show_coords";
    /** "true"/"false": hostile mob dots, the red ones. Default true. */
    public static final String PROP_MAP_SHOW_HOSTILE = "show_hostile";
    /** "true"/"false": passive and other mob dots, the green and orange ones. Default true. */
    public static final String PROP_MAP_SHOW_PASSIVE = "show_passive";
    /**
     * The mob dots: {@code decX,decZ,colourARGB,entityTypeId} entries separated by semicolons, in
     * map decoration units; a type of {@code minecraft:player} is drawn as a diamond.
     */
    public static final String PROP_MAP_DOTS = "mobs";
    /**
     * A key for each of {@link #PROP_MAP_DOTS}, in the same order, separated by commas: an entity's
     * id, say. A dot whose key was in the last update glides from where it is drawn to its new place
     * over {@link #PROP_INTERP_TICKS}, so dots sent every few ticks, with interp_ticks set to match,
     * move smoothly. A dot with an empty key, or a new one, is drawn where it is. Only a client with
     * {@link Capabilities#DECLARED_MOTION} glides; an older one draws each update where it lands.
     */
    public static final String PROP_MAP_DOT_KEYS = "mob_keys";
    /**
     * Places marked on the map, under the dots: {@code decX,decZ,colourARGB,icon} entries separated by
     * semicolons, in map decoration units. The icon is one of vanilla's map decorations by id
     * ({@code minecraft:red_banner}), drawn as vanilla draws a banner on a map, or empty for a small
     * square in the colour; an icon this client has no sprite for is drawn as the square. What
     * {@link MapsApi#markersFor} answers is meant to be sent this way. An older client draws none.
     *
     * @since 15.47.0
     */
    public static final String PROP_MAP_MARKERS = "markers";
    /**
     * Which point of the map is drawn at the frame's top left corner: {@code x,z} in map pixels, 0 to
     * 128 across the map, and beyond either way for ground past its edge. Empty, the default, for the
     * whole map in the frame, or centred on the player when it is zoomed in. Only a client with
     * {@link Capabilities#MAP_SHEETS} reads it.
     */
    public static final String PROP_MAP_VIEW = "view";
    /**
     * Other maps of the same scale to draw past this one's edge: {@code mapId,x,z} entries separated
     * by semicolons, x and z being where the other's top left corner is in this one's map pixels.
     * They go under this map where they overlap. The client draws those it has been sent the ground
     * of, as it is for any map in the player's inventory. Only a client with
     * {@link Capabilities#MAP_SHEETS} draws them.
     */
    public static final String PROP_MAP_SHEETS = "sheets";

    // ParticleBurst props
    /** Number of particles in the burst. Default 8. */
    public static final String PROP_PARTICLE_COUNT = "particle_count";
    /** Pixel size of each individual particle square. Default 3. */
    public static final String PROP_PARTICLE_SIZE = "particle_size";
    /**
     * Only {@code "orbit"}, the default, exists, and any other value orbits: particles evenly
     * spaced round a circle centred on the bounds, turning at {@link #PROP_SPEED}.
     */
    public static final String PROP_MOTION = "motion";
    /** Orbit radius in pixels. Defaults to half the component's shorter bound dimension. */
    public static final String PROP_RADIUS = "radius";
    /** Orbit angular speed in degrees/second. Negative values orbit the other direction. Default 90. */
    public static final String PROP_SPEED = "speed";
    /** Starting angle offset in degrees for the first particle. Default 0. */
    public static final String PROP_START_ANGLE = "start_angle";
}
