package justfatlard.pandorical.api;

import java.util.List;

/** The capability strings of the Pandorical handshake: clients declare {@link #CLIENT}. */
public final class Capabilities {
    private Capabilities() {}

    public static final String SCREENS = "screens";
    public static final String CONTENT = "content";
    public static final String HUD = "hud";
    public static final String CAMERA = "camera";
    public static final String STRUCTURES = "structures";
    public static final String ENTITY_OVERLAYS = "entity_overlays";
    public static final String CHEST_OVERLAYS = "chest_overlays";
    public static final String KEYBINDS = "keybinds";
    public static final String HUD_ELEMENTS = "hud_elements";
    public static final String SKINS = "skins";
    public static final String RENDER_POLICY = "render_policy";
    public static final String ANIMATIONS = "animations";
    public static final String MOUNT_POLICY = "mount_policy";
    /** The client stands on and is carried by structures marked walkable. */
    public static final String WALKABLE_STRUCTURES = "walkable_structures";
    /** The client keeps the sea out of the cells a structure marks dry. */
    public static final String DRY_STRUCTURES = "dry_structures";
    /** The client draws structures at the scale they are set to. */
    public static final String SCALED_STRUCTURES = "scaled_structures";
    /** The client takes the shapes the server sets by position; see {@link BlockShapeApi}. */
    public static final String BLOCK_SHAPES = "block_shapes";
    /** The client sounds and crumbles a position like the material the server sets; see {@link BlockMaterialApi}. */
    public static final String BLOCK_MATERIALS = "block_materials";
    /** The client draws a structure block carrying a drawing as that build; see {@link StructureDrawings}. */
    public static final String STRUCTURE_CELLS = "structure_cells";
    /**
     * The client moves what a component declares rather than what it is last told: map dots glide
     * by {@link ComponentType#PROP_MAP_DOT_KEYS}, and a rotation with {@link ComponentType#PROP_TURN_RATE}
     * turns at that rate.
     */
    public static final String DECLARED_MOTION = "declared_motion";
    /** The client draws builds in the chunk's own mesh; see {@link BlockCellsApi}. */
    public static final String BLOCK_CELLS = "block_cells";
    /** The client holds keys for a screen through {@link ComponentType#KEYS}. */
    public static final String HELD_KEYS = "held_keys";
    /** The client draws a map from where {@link ComponentType#PROP_MAP_VIEW} says, with {@link ComponentType#PROP_MAP_SHEETS} beside it. */
    public static final String MAP_SHEETS = "map_sheets";

    /**
     * What a server announces about itself, for its clients to read. These are not client
     * capabilities: {@link PandoricalApi#hasCapability} is false for them for every player, because
     * no client ever declares one.
     */
    public static final class Server {
        private Server() {}

        /** The server has a mods menu to open. */
        public static final String SETTINGS = "settings";
        /** The server marks blocks. */
        public static final String BLOCK_MARKS = "block_marks";
    }

    /** What a Pandorical client of this version declares. */
    public static final List<String> CLIENT = List.of(SCREENS, CONTENT, HUD, CAMERA, STRUCTURES, ENTITY_OVERLAYS,
        CHEST_OVERLAYS, KEYBINDS, HUD_ELEMENTS, SKINS, RENDER_POLICY, ANIMATIONS, MOUNT_POLICY, WALKABLE_STRUCTURES,
        DRY_STRUCTURES, SCALED_STRUCTURES, BLOCK_SHAPES, BLOCK_MATERIALS, STRUCTURE_CELLS, DECLARED_MOTION, HELD_KEYS, MAP_SHEETS, BLOCK_CELLS);

    /** What a Pandorical server of this version announces. */
    public static final List<String> SERVER = List.of(SCREENS, CONTENT, CAMERA, HUD, STRUCTURES, ENTITY_OVERLAYS,
        CHEST_OVERLAYS, KEYBINDS, HUD_ELEMENTS, SKINS, RENDER_POLICY, ANIMATIONS, MOUNT_POLICY, Server.SETTINGS,
        Server.BLOCK_MARKS, WALKABLE_STRUCTURES, DRY_STRUCTURES, SCALED_STRUCTURES, BLOCK_SHAPES, BLOCK_MATERIALS,
        STRUCTURE_CELLS, DECLARED_MOTION, HELD_KEYS, MAP_SHEETS, BLOCK_CELLS);

    /** True for a string only a server announces, which no client can ever declare. */
    static boolean isServerOnly(String capability) {
        return Server.SETTINGS.equals(capability) || Server.BLOCK_MARKS.equals(capability);
    }
}
