package justfatlard.pandorical.client.structure;

import justfatlard.pandorical.Pandorical;
import justfatlard.pandorical.api.RelPos;
import justfatlard.pandorical.protocol.DespawnStructureS2C;
import justfatlard.pandorical.protocol.SetStructureDryS2C;
import justfatlard.pandorical.protocol.SetStructureVisibleS2C;
import justfatlard.pandorical.protocol.SetStructureWalkableS2C;
import justfatlard.pandorical.protocol.SpawnStructureS2C;
import justfatlard.pandorical.protocol.StructureBlockEntry;
import justfatlard.pandorical.protocol.StructureRelPos;
import justfatlard.pandorical.protocol.UpdateStructureBlocksS2C;
import justfatlard.pandorical.protocol.UpdateStructurePoseS2C;
import justfatlard.pandorical.structure.DryCells;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Client structures. Each server pose is blended in over {@link #INTERPOLATION_TICKS} ticks, and
 * a frame is drawn between the last two ticked poses like an entity. Ticked at the start of the
 * client tick, before entities, so a player carried by a deck ({@link StructureDecks}) moves by
 * the same step the deck is drawn moving. Riders blend by the same
 * rule ({@code StructureInterpolationHandler}) so they are drawn where the deck is.
 */
public final class StructureManager {
    private StructureManager() {}

    /** Fixed, not derived from the update interval; suits updates about once per server tick. */
    public static final int INTERPOLATION_TICKS = 3;

    /** Two seconds of drawn poses, past any ping worth sailing with; see {@link ClientStructure#drawnAgo}. */
    private static final int DRAWN_KEPT = 40;

    private static final Map<String, ClientStructure> structures = new ConcurrentHashMap<>();

    public static void handleSpawn(SpawnStructureS2C payload) {
        Map<RelPosKey, BlockState> blocks = new LinkedHashMap<>();
        for (StructureBlockEntry entry : payload.blocks()) {
            blocks.put(new RelPosKey(entry.x(), entry.y(), entry.z()), entry.state());
        }
        StructurePoseSnapshot pose = new StructurePoseSnapshot(payload.x(), payload.y(), payload.z(), payload.yaw());
        ClientStructure replaced = structures.put(payload.structureId(), new ClientStructure(blocks, pose, payload.visible()));
        if (replaced != null) replaced.releaseMesh();
        Pandorical.LOGGER.debug("Structure '{}' spawned with {} blocks", payload.structureId(), blocks.size());
    }

    public static void handleUpdatePose(UpdateStructurePoseS2C payload) {
        ClientStructure structure = structures.get(payload.structureId());
        if (structure == null) return;
        structure.pushPose(new StructurePoseSnapshot(payload.x(), payload.y(), payload.z(), payload.yaw()));
    }

    public static void handleUpdateBlocks(UpdateStructureBlocksS2C payload) {
        ClientStructure structure = structures.get(payload.structureId());
        if (structure == null) return;

        for (StructureBlockEntry entry : payload.added()) {
            RelPosKey key = new RelPosKey(entry.x(), entry.y(), entry.z());
            structure.blocks.put(key, entry.state());
            structure.drawings.remove(key);
            structure.signs.remove(key);
        }
        for (StructureRelPos pos : payload.removed()) {
            RelPosKey key = new RelPosKey(pos.x(), pos.y(), pos.z());
            structure.blocks.remove(key);
            structure.drawings.remove(key);
            structure.signs.remove(key);
        }
        for (StructureBlockEntry entry : payload.changed()) {
            structure.blocks.put(new RelPosKey(entry.x(), entry.y(), entry.z()), entry.state());
        }
        structure.boundsStale = true;
        structure.revision++;
    }

    public static void handleSetVisible(SetStructureVisibleS2C payload) {
        ClientStructure structure = structures.get(payload.structureId());
        if (structure == null) return;
        if (structure.visible && !payload.visible()) StructureDecks.hidden(structure);
        structure.visible = payload.visible();
    }

    public static void handleSetWalkable(SetStructureWalkableS2C payload) {
        ClientStructure structure = structures.get(payload.structureId());
        if (structure == null) return;
        structure.walkable = payload.walkable();
    }

    public static void handleSetDry(SetStructureDryS2C payload) {
        ClientStructure structure = structures.get(payload.structureId());
        if (structure == null) return;
        structure.dry = new DryCells(payload.cells().stream().map(p -> new RelPos(p.x(), p.y(), p.z())).toList());
    }

    public static void handleSetScale(justfatlard.pandorical.protocol.SetStructureScaleS2C payload) {
        ClientStructure structure = structures.get(payload.structureId());
        if (structure == null) return;
        structure.scale = payload.scale();
    }

    public static void handleSetTextureSpan(justfatlard.pandorical.protocol.SetStructureTextureSpanS2C payload) {
        ClientStructure structure = structures.get(payload.structureId());
        if (structure == null) return;
        structure.textureSpan = Math.max(1, payload.span());
    }

    public static void handleSetSigns(justfatlard.pandorical.protocol.SetStructureSignsS2C payload) {
        ClientStructure structure = structures.get(payload.structureId());
        if (structure == null) return;
        for (justfatlard.pandorical.protocol.SetStructureSignsS2C.Entry entry : payload.entries()) {
            RelPosKey key = new RelPosKey(entry.x(), entry.y(), entry.z());
            if (structure.blocks.containsKey(key)) structure.signs.put(key, entry.words());
        }
        structure.revision++;
    }

    /** Each drawing culled and turned here, once, not as it is drawn. */
    public static void handleSetDrawings(justfatlard.pandorical.protocol.SetStructureDrawingsS2C payload) {
        ClientStructure structure = structures.get(payload.structureId());
        if (structure == null) return;
        for (justfatlard.pandorical.protocol.SetStructureDrawingsS2C.Entry entry : payload.entries()) {
            RelPosKey key = new RelPosKey(entry.x(), entry.y(), entry.z());
            if (structure.blocks.containsKey(key)) structure.drawings.put(key, StructureDrawing.of(entry, 1));
        }
        structure.revision++;
    }

    /** As {@link #handleSetDrawings(justfatlard.pandorical.protocol.SetStructureDrawingsS2C)}, each with its texture span. */
    public static void handleSetDrawings(justfatlard.pandorical.protocol.SetStructureDrawingsV2S2C payload) {
        ClientStructure structure = structures.get(payload.structureId());
        if (structure == null) return;
        for (justfatlard.pandorical.protocol.SetStructureDrawingsV2S2C.Entry spanned : payload.entries()) {
            justfatlard.pandorical.protocol.SetStructureDrawingsS2C.Entry entry = spanned.drawing();
            RelPosKey key = new RelPosKey(entry.x(), entry.y(), entry.z());
            if (structure.blocks.containsKey(key)) structure.drawings.put(key, StructureDrawing.of(entry, spanned.textureSpan()));
        }
        structure.revision++;
    }

    public static void handleDespawn(DespawnStructureS2C payload) {
        ClientStructure gone = structures.remove(payload.structureId());
        if (gone != null) gone.releaseMesh();
    }

    /** Whether a walkable structure was drawn moving this tick; see {@link StructureDecks#deckStep}. */
    private static boolean deckMoving;

    /** Client ticks counted, for what is done every few ticks rather than every frame. */
    private static int ticks;

    static int ticks() {
        return ticks;
    }

    /** Once per client tick. */
    public static void tick() {
        ticks++;
        boolean moving = false;
        for (ClientStructure structure : structures.values()) {
            structure.tick();
            if (structure.walkable && structure.visible && !structure.lastTick.equals(structure.thisTick)) moving = true;
        }
        deckMoving = moving;
    }

    /**
     * Whether any walkable structure moved this tick: asked for every living thing every tick, so
     * the answer when nothing is sailing costs one field read.
     */
    public static boolean anyDeckMoving() {
        return deckMoving;
    }

    public static Collection<ClientStructure> getActive() {
        return structures.values();
    }

    /** Every structure, by the id the server knows it by. */
    public static Map<String, ClientStructure> byId() {
        return java.util.Collections.unmodifiableMap(structures);
    }

    /** Forgets every structure, and frees what each holds on the GPU. */
    public static void clear() {
        for (ClientStructure structure : structures.values()) structure.releaseMesh();
        structures.clear();
        StructureDecks.forget();
        deckMoving = false;
    }

    public record RelPosKey(int x, int y, int z) {}

    public record StructurePoseSnapshot(double x, double y, double z, float yaw) {}

    public static final class ClientStructure {
        public final Map<RelPosKey, BlockState> blocks;
        /** Blocks drawn as a build in their place, until the block is replaced or removed; see {@link StructureRenderer}. */
        final Map<RelPosKey, StructureDrawing> drawings = new java.util.HashMap<>();
        /** What is written on its signs, as the game saves it; see {@link StructureSigns}. */
        final Map<RelPosKey, net.minecraft.nbt.CompoundTag> signs = new java.util.HashMap<>();
        public boolean visible;
        public boolean walkable;
        /** Where the sea is kept out; see {@link StructureHolds}. */
        public DryCells dry = new DryCells(java.util.List.of());
        /** How large it is drawn; see {@link StructureRenderer}. */
        public float scale = 1.0F;
        /** How many of its blocks one copy of a texture spans; see {@link TextureSpan}. */
        public int textureSpan = 1;

        /** Ticks a hidden walkable structure stays solid; see {@link StructureDecks#hidden}. */
        int solidTicks;
        /** Ticks more it may wait, solid, for the blocks that replace it; see {@link StructureDecks#landed}. */
        int landingTicks;

        private boolean boundsStale = true;
        private int minX, minY, minZ, maxX, maxY, maxZ;

        /** Counts changes to {@link #blocks}, so what is drawn of them is worked out once per change. */
        private int revision;
        private StructureRenderer.DrawList drawList;
        /** Its blocks baked for drawing, or null until it is first drawn; see {@link StructureMeshes}. */
        StructureMesh mesh;
        /** What a bake last failed on, so it is not tried again every frame until something changes. */
        StructureMesh.Key meshFailed;

        private StructurePoseSnapshot previousPose;
        private StructurePoseSnapshot targetPose;
        private int ticksSinceUpdate = INTERPOLATION_TICKS;

        private StructurePoseSnapshot lastTick;
        private StructurePoseSnapshot thisTick;

        /** The poses drawn on recent ticks, newest first; see {@link #drawnAgo}. */
        private final java.util.ArrayDeque<StructurePoseSnapshot> drawn = new java.util.ArrayDeque<>();

        ClientStructure(Map<RelPosKey, BlockState> blocks, StructurePoseSnapshot initialPose, boolean visible) {
            this.blocks = blocks;
            this.previousPose = initialPose;
            this.targetPose = initialPose;
            this.lastTick = initialPose;
            this.thisTick = initialPose;
            this.visible = visible;
        }

        void pushPose(StructurePoseSnapshot newPose) {
            this.previousPose = thisTick;
            this.targetPose = newPose;
            this.ticksSinceUpdate = 0;
        }

        void tick() {
            lastTick = thisTick;
            if (ticksSinceUpdate < INTERPOLATION_TICKS) ticksSinceUpdate++;
            thisTick = blended(ticksSinceUpdate / (float) INTERPOLATION_TICKS);
            drawn.addFirst(thisTick);
            if (drawn.size() > DRAWN_KEPT) drawn.removeLast();
            if (visible) {
                solidTicks = 0;
            } else if (landingTicks > 0 && !StructureDecks.landed(this)) {
                landingTicks--;
            } else {
                landingTicks = 0;
                if (solidTicks > 0) solidTicks--;
            }
        }

        /** The pose drawn this many ticks ago, or the oldest kept; 0 is {@link #thisTick}. */
        public StructurePoseSnapshot drawnAgo(int ticks) {
            if (ticks <= 0 || drawn.isEmpty()) return thisTick;
            if (ticks >= drawn.size()) return drawn.getLast();
            var poses = drawn.iterator();
            for (int i = 0; i < ticks; i++) poses.next();
            return poses.next();
        }

        /**
         * The newest pose the server sent, which the blend is heading for: the pose that what the
         * server moves along with it, sent in the same pass, was placed against.
         */
        public StructurePoseSnapshot newest() {
            return targetPose;
        }

        /** The pose drawn at the end of the previous tick. */
        public StructurePoseSnapshot lastTick() {
            return lastTick;
        }

        /** The pose drawn at the end of this tick. */
        public StructurePoseSnapshot thisTick() {
            return thisTick;
        }

        /** Stop blending and stand at the newest pose the server sent. */
        void settle() {
            previousPose = targetPose;
            lastTick = targetPose;
            thisTick = targetPose;
            ticksSinceUpdate = INTERPOLATION_TICKS;
            drawn.clear();
        }

        int revision() {
            return revision;
        }

        /** Its baked mesh, or null while it has none or is drawn block by block. */
        public StructureMesh mesh() {
            return mesh;
        }

        /** Frees its baked mesh; it is baked again the next time it is drawn. */
        void releaseMesh() {
            if (mesh != null) mesh.close();
            mesh = null;
        }

        StructureRenderer.DrawList drawList(net.minecraft.client.multiplayer.ClientLevel level) {
            StructureRenderer.DrawList now = drawList;
            if (now == null || now.revision != revision || now.dry != dry || now.level != level) {
                now = drawList = new StructureRenderer.DrawList(this, revision, level);
            }
            return now;
        }

        /** Whether any block lies in these relative bounds, inclusive. */
        boolean mayHold(int x0, int y0, int z0, int x1, int y1, int z1) {
            if (boundsStale) recomputeBounds();
            return x1 >= minX && x0 <= maxX && y1 >= minY && y0 <= maxY && z1 >= minZ && z0 <= maxZ;
        }

        private void recomputeBounds() {
            minX = minY = minZ = Integer.MAX_VALUE;
            maxX = maxY = maxZ = Integer.MIN_VALUE;
            for (RelPosKey key : blocks.keySet()) {
                minX = Math.min(minX, key.x()); maxX = Math.max(maxX, key.x());
                minY = Math.min(minY, key.y()); maxY = Math.max(maxY, key.y());
                minZ = Math.min(minZ, key.z()); maxZ = Math.max(maxZ, key.z());
            }
            boundsStale = false;
        }

        /** What this block is drawn as instead of itself, or null. */
        public StructureDrawing drawingAt(int x, int y, int z) {
            return drawings.get(new RelPosKey(x, y, z));
        }

        /** How many blocks are drawn as a build. */
        public int drawingCount() {
            return drawings.size();
        }

        public StructurePoseSnapshot interpolated(float partialTick) {
            if (partialTick >= 1.0f) return thisTick;
            if (partialTick <= 0.0f) return lastTick;
            return between(lastTick, thisTick, partialTick);
        }

        private StructurePoseSnapshot blended(float t) {
            if (t >= 1.0f) return targetPose;
            if (t <= 0.0f) return previousPose;
            return between(previousPose, targetPose, t);
        }

        private static StructurePoseSnapshot between(StructurePoseSnapshot from, StructurePoseSnapshot to, float t) {
            return new StructurePoseSnapshot(
                lerp(t, from.x(), to.x()),
                lerp(t, from.y(), to.y()),
                lerp(t, from.z(), to.z()),
                lerpAngle(t, from.yaw(), to.yaw()));
        }

        private static double lerp(float t, double start, double end) {
            return start + t * (end - start);
        }

        private static float lerpAngle(float t, float start, float end) {
            return start + t * wrapDegrees(end - start);
        }

        private static float wrapDegrees(float degrees) {
            float wrapped = degrees % 360.0f;
            if (wrapped >= 180.0f) wrapped -= 360.0f;
            if (wrapped < -180.0f) wrapped += 360.0f;
            return wrapped;
        }
    }
}
