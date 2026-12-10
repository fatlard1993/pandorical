package justfatlard.pandorical.client.ambience;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.tag.convention.v2.ConventionalBiomeTags;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.MoonPhase;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import justfatlard.pandorical.client.portal.PortalViews;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BellBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Where the player is, as an ear would take it in, by the names a strand's amount is written in.
 * Most run 0 to 1; {@code altitude} is blocks above sea level and {@code temperature} the biome's.
 * A look around is taken every couple of seconds; {@code gust}, {@code storm_coming},
 * {@code after_rain}, {@code health} and {@code dripping} move between looks and are kept by the
 * ambience itself. A step strand hears them as the walker's: see {@link #about}.
 *
 * <p>Biomes are read by the convention tags, so a mod's forest sounds like a forest.
 */
public final class Surroundings {
    /** Every name an amount may use. */
    public static final Set<String> NAMES = Set.of(
        "overworld", "nether", "end", "submerged",
        "open", "underground", "indoors", "outdoors", "outside", "cavern", "altitude",
        "daylight", "night", "dawn", "dusk", "full_moon",
        "rain", "snow", "thin_ice", "opening", "thunder", "storm_coming", "after_rain", "gust",
        "insects", "eyeblossoms_open", "creaking_active", "temperature",
        "forest", "jungle", "taiga", "swamp", "grassland", "savanna", "desert", "badlands", "snowy",
        "beach", "ocean", "river", "peaks", "pale_garden", "mushroom",
        "deep_dark", "lush_caves", "dripstone_caves",
        "leaves", "water", "lava", "ice", "flowers", "crops", "bell",
        "health", "dripping", "self", "sprinting", "sneaking", "armor", "brushing", "rained_on", "fall", "waterfall", "air", "portal", "weeping", "riding", "speed", "blocking", "soft", "raid", "dreaming", "hush");

    private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    public static final Surroundings NOWHERE = new Surroundings(null, List.of(), List.of(), List.of(), null);

    private final Map<String, Float> values = new HashMap<>();
    private final @Nullable Identifier dimension;
    private final List<Holder<Biome>> biomes;
    private final List<BlockState> blocks;
    /** The block on top of each column around, what rain falls on. */
    private final List<BlockState> tops;
    private final @Nullable BlockPos bell;
    private final Map<String, Float> asked = new HashMap<>();
    /** The nearest of each kind of block and block entity found, and of each kind of entity, for {@code near} and {@code entity}. */
    private final Map<Block, BlockPos> landmarks = new HashMap<>();
    /** The nearest of each kind of open water and lava out to 48 blocks: sea, stream, lake, lava. */
    private final Map<String, BlockPos> places = new HashMap<>();
    /** Indoors or in a cave, the nearest way out to the sky: a window, a door, a cave mouth. */
    private @Nullable Vec3 opening;
    /** The nearest lit one of each kind of block that can be lit, a furnace or a campfire: what {@code near("id[lit]")} asks for. */
    private final Map<Block, BlockPos> lit = new HashMap<>();
    /** The nearest item frame holding each kind of item. */
    private final Map<net.minecraft.world.item.Item, net.minecraft.world.entity.Entity> framed = new HashMap<>();
    private final Map<net.minecraft.world.entity.EntityType<?>, net.minecraft.world.entity.Entity> creatures = new HashMap<>();
    /** How many of each kind of creature are awake within {@link #COUNT_REACH}, for {@code count}. */
    private final Map<net.minecraft.world.entity.EntityType<?>, Integer> awake = new HashMap<>();
    private BlockPos centre = BlockPos.ZERO;
    /** The nearest portal's middle, and what lies past it as far as this client can tell. */
    private @Nullable Vec3 portal;
    private @Nullable Surroundings far;
    /** Whose hands and armor {@code holding} and {@code wearing} look at: the player, or a walker. */
    private @Nullable LivingEntity subject;

    private Surroundings(@Nullable Identifier dimension, List<Holder<Biome>> biomes, List<BlockState> blocks, List<BlockState> tops, @Nullable BlockPos bell) {
        this.dimension = dimension;
        this.biomes = biomes;
        this.blocks = blocks;
        this.tops = tops;
        this.bell = bell;
    }

    public float get(String name) {
        return values.getOrDefault(name, 0.0F);
    }

    void set(String name, float value) {
        values.put(name, value);
    }

    public boolean is(String name) {
        return get(name) != 0.0F;
    }

    /** A landmark this far off is not near at all; one this close is as near as it gets. */
    private static final float LANDMARK_REACH = 32.0F;
    private static final float CREATURE_REACH = 64.0F;

    /**
     * How near the nearest of these blocks is, by id or {@code #tag}: 1 beside it, 0 at 32 blocks.
     * Any block within twelve across and eight up or down is seen; a block entity (a spawner, a
     * shrieker, suspicious sand) much further.
     */
    public float near(String name) {
        BlockPos at = nearest(name);
        return at == null ? 0.0F : Math.max(0.0F, 1.0F - (float) Math.sqrt(at.distSqr(centre)) / LANDMARK_REACH);
    }

    /** Where the nearest of these blocks stands, if one was seen. */
    public @Nullable BlockPos nearest(String name) {
        boolean litOnly = name.endsWith(LIT);
        Predicate<Holder<Block>> match = blockMatch(litOnly ? name.substring(0, name.length() - LIT.length()) : name);
        BlockPos best = null;
        double bestDistance = Double.MAX_VALUE;
        for (var entry : (litOnly ? lit : landmarks).entrySet()) {
            if (!match.test(entry.getKey().builtInRegistryHolder())) continue;
            double distance = entry.getValue().distSqr(centre);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = entry.getValue();
            }
        }
        return best;
    }

    private static final String LIT = "[lit]";
    private static final int PLACE_REACH = 48;
    private static final int PLACE_STEP = 6;
    private static final float OPENING_REACH = 16.0F;
    /** The kinds of place {@code place("...")} knows. */
    static final java.util.Set<String> PLACES = java.util.Set.of("sea", "stream", "lake", "lava");

    /** How near the nearest place of this kind is: 1 at it, 0 at 48 blocks. */
    public float place(String kind) {
        BlockPos at = places.get(kind);
        return at == null || centre == null ? 0.0F : Math.max(0.0F, 1.0F - (float) Math.sqrt(at.distSqr(centre)) / PLACE_REACH);
    }

    /** Where the nearest place of this kind is, if one is near. */
    public @Nullable BlockPos placed(String kind) {
        return places.get(kind);
    }

    /** The nearest way out to the sky, indoors or in a cave; null outside or shut in. */
    public @Nullable Vec3 opening() {
        return opening;
    }

    /**
     * The open water and lava at the surface around, sampled a column every six blocks: the sea
     * where the biome is ocean or beach, a stream where water flows or the biome is a river, a lake
     * anywhere else still, and lava. Underground the surface is not heard; lava the column scan saw
     * stands for it.
     */
    private static void findPlaces(ClientLevel level, BlockPos at, Surroundings s, boolean underground) {
        if (!underground) {
            BlockPos.MutableBlockPos column = new BlockPos.MutableBlockPos();
            for (int dx = -PLACE_REACH; dx <= PLACE_REACH; dx += PLACE_STEP) {
                for (int dz = -PLACE_REACH; dz <= PLACE_REACH; dz += PLACE_STEP) {
                    if (dx * dx + dz * dz > PLACE_REACH * PLACE_REACH) continue;
                    int x = at.getX() + dx, z = at.getZ() + dz;
                    column.set(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1, z);
                    var fluid = level.getFluidState(column);
                    if (fluid.isEmpty()) continue;
                    String kind;
                    if (fluid.is(FluidTags.LAVA)) {
                        kind = "lava";
                    } else {
                        Holder<Biome> biome = level.getBiome(column);
                        if (biome.is(ConventionalBiomeTags.IS_OCEAN) || biome.is(ConventionalBiomeTags.IS_BEACH)) kind = "sea";
                        else if (!fluid.isSource() || biome.is(ConventionalBiomeTags.IS_RIVER)) kind = "stream";
                        else kind = "lake";
                    }
                    BlockPos here = column.immutable();
                    s.places.merge(kind, here, (a, b) -> a.distSqr(at) <= b.distSqr(at) ? a : b);
                }
            }
        }
        BlockPos lava = s.landmarks.get(net.minecraft.world.level.block.Blocks.LAVA);
        if (lava != null) s.places.merge("lava", lava, (a, b) -> a.distSqr(at) <= b.distSqr(at) ? a : b);
    }

    /**
     * Indoors, the nearest point the sky can be seen from, looking out level, a little down and up
     * in sixteen directions: where the wind and the night come in.
     */
    private static @Nullable Vec3 findOpening(ClientLevel level, Vec3 eye) {
        Vec3 nearest = null;
        double best = Double.MAX_VALUE;
        BlockPos.MutableBlockPos probe = new BlockPos.MutableBlockPos();
        for (double rise : new double[] {-0.2, 0.0, 0.45}) {
            for (int i = 0; i < 16; i++) {
                double angle = i * Math.PI / 8;
                Vec3 step = new Vec3(Math.cos(angle), rise, Math.sin(angle)).normalize().scale(0.5);
                Vec3 point = eye;
                for (int n = 1; n <= OPENING_REACH * 2 && n * 0.5 < best; n++) {
                    point = point.add(step);
                    probe.set(point.x, point.y, point.z);
                    var state = level.getBlockState(probe);
                    if (state.isSolidRender()) break;
                    if (level.canSeeSky(probe)) {
                        best = n * 0.5;
                        nearest = point;
                        break;
                    }
                }
            }
        }
        return nearest;
    }
    private static final float FRAMED_REACH = 16.0F;

    /** How near the nearest item frame holding this item is, by item id or {@code #tag}: 1 beside it, 0 at 16 blocks. */
    public float framed(String name) {
        var found = frame(name);
        return found == null ? 0.0F : Math.max(0.0F, 1.0F - (float) Math.sqrt(found.blockPosition().distSqr(centre)) / FRAMED_REACH);
    }

    /** The nearest item frame holding this item, if one is still there. */
    public net.minecraft.world.entity.@Nullable Entity frame(String name) {
        Predicate<Holder<net.minecraft.world.item.Item>> match;
        if (name.startsWith("#")) {
            var tag = TagKey.create(Registries.ITEM, Identifier.parse(name.substring(1)));
            match = holder -> holder.is(tag);
        } else {
            Identifier id = Identifier.parse(name);
            match = holder -> holder.is(id);
        }
        net.minecraft.world.entity.Entity best = null;
        double bestDistance = Double.MAX_VALUE;
        for (var entry : framed.entrySet()) {
            if (entry.getValue().isRemoved() || !match.test(entry.getKey().builtInRegistryHolder())) continue;
            double distance = entry.getValue().blockPosition().distSqr(centre);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = entry.getValue();
            }
        }
        return best;
    }

    /** How near the nearest of these creatures is, by entity type id or {@code #tag}: 1 beside one, 0 at 64 blocks. */
    public float entity(String name) {
        var found = creature(name);
        return found == null ? 0.0F : Math.max(0.0F, 1.0F - (float) Math.sqrt(found.blockPosition().distSqr(centre)) / CREATURE_REACH);
    }

    /** Creatures this far off are counted; a village's bustle is the villagers within it. */
    private static final float COUNT_REACH = 32.0F;

    /**
     * How many of these creatures, by entity type id or {@code #tag}, are awake within 32 blocks:
     * a sleeping villager isn't counted, so a village quietens as it goes to bed.
     */
    public float count(String name) {
        Predicate<Holder<net.minecraft.world.entity.EntityType<?>>> match = entityMatch(name);
        int total = 0;
        for (var entry : awake.entrySet()) {
            if (match.test(entry.getKey().builtInRegistryHolder())) total += entry.getValue();
        }
        return total;
    }

    private static Predicate<Holder<net.minecraft.world.entity.EntityType<?>>> entityMatch(String name) {
        if (name.startsWith("#")) {
            var tag = TagKey.create(Registries.ENTITY_TYPE, Identifier.parse(name.substring(1)));
            return holder -> holder.is(tag);
        }
        Identifier id = Identifier.parse(name);
        return holder -> holder.is(id);
    }

    /** The nearest of these creatures this client can see, if any is still there. */
    public net.minecraft.world.entity.@Nullable Entity creature(String name) {
        Predicate<Holder<net.minecraft.world.entity.EntityType<?>>> match = entityMatch(name);
        net.minecraft.world.entity.Entity best = null;
        double bestDistance = Double.MAX_VALUE;
        for (var entry : creatures.entrySet()) {
            if (entry.getValue().isRemoved() || !match.test(entry.getKey().builtInRegistryHolder())) continue;
            double distance = entry.getValue().blockPosition().distSqr(centre);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = entry.getValue();
            }
        }
        return best;
    }

    private static Predicate<Holder<Block>> blockMatch(String name) {
        if (name.startsWith("#")) {
            TagKey<Block> tag = TagKey.create(Registries.BLOCK, Identifier.parse(name.substring(1)));
            return holder -> holder.is(tag);
        }
        Identifier id = Identifier.parse(name);
        return holder -> holder.is(id);
    }

    /** The middle of the nearest portal heard, if any, for a strand that sounds from its far side. */
    public @Nullable Vec3 portal() {
        return portal;
    }

    /**
     * What lies past the nearest portal, by the same names: its world, its biome and blocks when the
     * server shows its far side, and otherwise vanilla's guess, the nether past an overworld portal
     * and the overworld past a nether one. {@code portal} and {@code weeping} are the near portal's.
     */
    public @Nullable Surroundings far() {
        return far;
    }

    /** The nearest bell heard, if any, for a strand that rings from it. */
    public @Nullable BlockPos bell() {
        return bell;
    }

    /** The share of the land around that is this biome, or in this tag when it starts with #. */
    public float biome(String name) {
        return asked.computeIfAbsent("biome " + name, key -> {
            if (biomes.isEmpty()) return 0.0F;
            int n = 0;
            if (name.startsWith("#")) {
                TagKey<Biome> tag = TagKey.create(Registries.BIOME, Identifier.parse(name.substring(1)));
                for (Holder<Biome> biome : biomes) if (biome.is(tag)) n++;
            } else {
                ResourceKey<Biome> id = ResourceKey.create(Registries.BIOME, Identifier.parse(name));
                for (Holder<Biome> biome : biomes) if (biome.is(id)) n++;
            }
            return n / (float) biomes.size();
        });
    }

    /** How much of what is near is this block, or in this tag; a tenth of the blocks around is already all of it. */
    public float block(String name) {
        return asked.computeIfAbsent("block " + name, key -> {
            if (blocks.isEmpty()) return 0.0F;
            int n = 0;
            if (name.startsWith("#")) {
                TagKey<Block> tag = TagKey.create(Registries.BLOCK, Identifier.parse(name.substring(1)));
                for (BlockState state : blocks) if (state.is(tag)) n++;
            } else {
                Identifier id = Identifier.parse(name);
                for (BlockState state : blocks) if (state.typeHolder().is(id)) n++;
            }
            return share(n, blocks.size());
        });
    }

    /**
     * Speaking of someone: their hands and armor answer {@code holding} and {@code wearing}, and
     * {@code self}, {@code sprinting}, {@code sneaking} and {@code armor} are theirs.
     */
    void about(LivingEntity who, boolean self) {
        subject = who;
        set("self", self ? 1 : 0);
        set("brushing", brushed(who) != null ? 1 : 0);
        set("rained_on", who.level().isRainingAt(who.blockPosition()) || who.level().isRainingAt(who.blockPosition().above()) ? 1 : 0);
        set("sprinting", who.isSprinting() ? 1 : 0);
        set("sneaking", who.isCrouching() ? 1 : 0);
        int worn = 0;
        for (EquipmentSlot slot : ARMOR) if (!who.getItemBySlot(slot).isEmpty()) worn++;
        set("armor", worn / (float) ARMOR.length);
        moving(who);
    }

    /**
     * How the one spoken of is moving: {@code riding} anything, {@code speed} in blocks a second
     * across the ground (their mount's when riding), and {@code blocking} with a shield raised.
     */
    void moving(LivingEntity who) {
        net.minecraft.world.entity.Entity carrier = who.getVehicle() != null ? who.getVehicle() : who;
        double dx = carrier.getX() - carrier.xo, dz = carrier.getZ() - carrier.zo;
        set("riding", who.getVehicle() != null ? 1 : 0);
        set("speed", (float) Math.sqrt(dx * dx + dz * dz) * 20.0F);
        set("blocking", who.isBlocking() ? 1 : 0);
    }

    /**
     * The plant the walker's legs are passing through: anything at the feet or knees with no
     * collision that is not air or bare water, so grass, flowers, crops and bushes, a mod's too.
     */
    static @Nullable BlockState brushed(LivingEntity who) {
        BlockPos feet = who.blockPosition();
        for (BlockPos at : new BlockPos[] {feet, feet.above()}) {
            BlockState state = who.level().getBlockState(at);
            if (state.isAir() || state.getFluidState().isSource() && state.getFluidState().is(FluidTags.WATER)) continue;
            if (state.getCollisionShape(who.level(), at).isEmpty() && state.getFluidState().isEmpty()) return state;
        }
        return null;
    }

    /** 1 when the one spoken of holds this item, or one in this tag, in either hand. */
    public float holding(String name) {
        if (subject == null) return 0.0F;
        Predicate<Holder<Item>> match = item(name);
        return subject.getMainHandItem().is(match) || subject.getOffhandItem().is(match) ? 1.0F : 0.0F;
    }

    /** 1 when the one spoken of stands on this block, or one in this tag. */
    public float standingOn(String name) {
        if (subject == null) return 0.0F;
        BlockState on = subject.getBlockStateOn();
        if (name.startsWith("#")) return on.is(TagKey.create(Registries.BLOCK, Identifier.parse(name.substring(1)))) ? 1.0F : 0.0F;
        return on.typeHolder().is(Identifier.parse(name)) ? 1.0F : 0.0F;
    }

    /** 1 when the one spoken of rides this kind of entity, or one in this entity type tag. */
    public float vehicle(String name) {
        if (subject == null || subject.getVehicle() == null) return 0.0F;
        var type = subject.getVehicle().typeHolder();
        if (name.startsWith("#")) return type.is(TagKey.create(Registries.ENTITY_TYPE, Identifier.parse(name.substring(1)))) ? 1.0F : 0.0F;
        return type.is(Identifier.parse(name)) ? 1.0F : 0.0F;
    }

    /** The share of armor slots the one spoken of fills with this item, or ones in this tag. */
    public float wearing(String name) {
        if (subject == null) return 0.0F;
        Predicate<Holder<Item>> match = item(name);
        int n = 0;
        for (EquipmentSlot slot : ARMOR) if (subject.getItemBySlot(slot).is(match)) n++;
        return n / (float) ARMOR.length;
    }

    private static Predicate<Holder<Item>> item(String name) {
        if (name.startsWith("#")) {
            TagKey<Item> tag = TagKey.create(Registries.ITEM, Identifier.parse(name.substring(1)));
            return holder -> holder.is(tag);
        }
        Identifier id = Identifier.parse(name);
        return holder -> holder.is(id);
    }

    /** The share of the open-topped columns around whose top is this block, or in this tag: what rain is falling on. */
    public float rainOn(String name) {
        return asked.computeIfAbsent("rain on " + name, key -> {
            if (tops.isEmpty()) return 0.0F;
            int n = 0;
            if (name.startsWith("#")) {
                TagKey<Block> tag = TagKey.create(Registries.BLOCK, Identifier.parse(name.substring(1)));
                for (BlockState state : tops) if (state.is(tag)) n++;
            } else {
                Identifier id = Identifier.parse(name);
                for (BlockState state : tops) if (state.typeHolder().is(id) || fluidIs(state, id)) n++;
            }
            return n / (float) tops.size();
        });
    }

    /** Water and lava are fluids in their own registry; {@code "minecraft:water"} means the water in a block too. */
    private static boolean fluidIs(BlockState state, Identifier id) {
        return !state.getFluidState().isEmpty() && state.getFluidState().typeHolder().is(id);
    }

    public float dimension(String name) {
        return dimension != null && dimension.equals(Identifier.parse(name)) ? 1.0F : 0.0F;
    }

    private static float share(int count, int samples) {
        return samples == 0 ? 0.0F : Math.min(1.0F, count * 10.0F / samples);
    }

    /** Biome samples across a square this many blocks from the player each way. */
    private static final int BIOME_REACH = 48;
    private static final int BIOME_STEP = 24;
    /** Columns tested for open sky, out to this far. */
    private static final int SKY_REACH = 10;
    private static final int SKY_SAMPLES = 24;
    /** Blocks sampled at random within this many blocks. */
    private static final int BLOCK_REACH = 14;
    private static final int BLOCK_SAMPLES = 320;
    /** Every column out to this far is looked at, for rain and waterfalls, and this far up and down. */
    private static final int SCAN_REACH = 12;
    private static final int SCAN_TALL = 8;
    /** A bell this far off is still heard, faintly. */
    private static final int BELL_REACH = 96;

    /** A fresh look around; {@code before} tells morning from evening, since the light alone is the same at both. */
    public static Surroundings survey(ClientLevel level, Player player, RandomSource random, Surroundings before) {
        Vec3 eye = player.getEyePosition();
        BlockPos at = BlockPos.containing(eye);
        boolean overworldLike = level.dimension() == Level.OVERWORLD
            || level.dimension() != Level.NETHER && level.dimension() != Level.END
                && level.dimensionType().hasSkyLight() && !level.dimensionType().hasCeiling();

        List<Holder<Biome>> biomes = new ArrayList<>();
        for (int dx = -BIOME_REACH; dx <= BIOME_REACH; dx += BIOME_STEP) {
            for (int dz = -BIOME_REACH; dz <= BIOME_REACH; dz += BIOME_STEP) {
                int x = at.getX() + dx, z = at.getZ() + dz;
                biomes.add(level.getBiome(new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z)));
            }
        }
        List<BlockState> blocks = new ArrayList<>(BLOCK_SAMPLES);
        BlockPos.MutableBlockPos probe = new BlockPos.MutableBlockPos();
        int air = 0;
        for (int i = 0; i < BLOCK_SAMPLES; i++) {
            probe.set(at.getX() + random.nextInt(BLOCK_REACH * 2 + 1) - BLOCK_REACH,
                at.getY() + random.nextInt(BLOCK_REACH + 1) - BLOCK_REACH / 2,
                at.getZ() + random.nextInt(BLOCK_REACH * 2 + 1) - BLOCK_REACH);
            BlockState state = level.getBlockState(probe);
            blocks.add(state);
            if (state.isAir()) air++;
        }
        Map<Block, BlockPos> marked = new HashMap<>();
        BlockPos bell = nearestBell(level, at, marked);

        // Every column near: the block rain lands on, and any water falling past.
        List<BlockState> tops = new ArrayList<>();
        int fallingWater = 0;
        List<BlockPos> portalBlocks = new ArrayList<>();
        Map<Block, BlockPos> seen = new HashMap<>();
        for (int dx = -SCAN_REACH; dx <= SCAN_REACH; dx++) {
            for (int dz = -SCAN_REACH; dz <= SCAN_REACH; dz++) {
                int x = at.getX() + dx, z = at.getZ() + dz;
                int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1;
                if (top > level.getMinY()) tops.add(level.getBlockState(probe.set(x, top, z)));
                for (int dy = -SCAN_TALL; dy <= SCAN_TALL; dy++) {
                    BlockState state = level.getBlockState(probe.set(x, at.getY() + dy, z));
                    var fluid = state.getFluidState();
                    if (fluid.isFalling() && fluid.is(FluidTags.WATER)) fallingWater++;
                    if (state.is(Blocks.NETHER_PORTAL)) portalBlocks.add(probe.immutable());
                    if (!state.isAir()) {
                        BlockPos was = seen.get(state.getBlock());
                        if (was == null || probe.distSqr(at) < was.distSqr(at)) seen.put(state.getBlock(), probe.immutable());
                    }
                }
            }
        }

        Surroundings s = new Surroundings(level.dimension().identifier(), biomes, blocks, tops, bell);
        s.about(player, true);
        s.set("overworld", overworldLike ? 1 : 0);
        s.set("nether", level.dimension() == Level.NETHER ? 1 : 0);
        s.set("end", level.dimension() == Level.END ? 1 : 0);
        s.set("submerged", player.isEyeInFluid(FluidTags.WATER) ? 1 : 0);

        int openColumns = 0;
        for (int i = 0; i < SKY_SAMPLES; i++) {
            double angle = i * (Math.PI * 2 / SKY_SAMPLES);
            double reach = (i % 3) * SKY_REACH / 2.0;
            if (eye.y >= level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(eye.x + Math.cos(angle) * reach), Mth.floor(eye.z + Math.sin(angle) * reach))) {
                openColumns++;
            }
        }
        float open = openColumns / (float) SKY_SAMPLES;
        float depth = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ()) - (float) eye.y;
        float underground = open > 0.0F ? 0.0F : Math.clamp((depth - 4.0F) / 20.0F, 0.0F, 1.0F);
        boolean covered = eye.y < level.getHeight(Heightmap.Types.MOTION_BLOCKING, at.getX(), at.getZ());
        float indoors = covered && overworldLike ? (1.0F - open) * (1.0F - underground) : 0.0F;
        float outdoors = overworldLike && !s.is("submerged") ? open * (1.0F - underground) : 0.0F;
        s.set("open", open);
        s.set("underground", underground);
        s.set("indoors", indoors);
        s.set("outdoors", outdoors);
        // Heard through walls: what is outside comes in at a third.
        s.set("outside", s.is("submerged") ? 0 : Math.min(1.0F, outdoors + indoors * 0.35F));
        s.set("cavern", underground * Math.clamp((air / (float) BLOCK_SAMPLES - 0.3F) / 0.5F, 0.0F, 1.0F));
        s.set("altitude", (float) eye.y - level.getSeaLevel());

        float daylight = overworldLike ? level.environmentAttributes().getDimensionValue(EnvironmentAttributes.SKY_LIGHT_LEVEL) / 15.0F : 0.0F;
        float previous = before.get("daylight");
        boolean twilight = daylight > 0.2F && daylight < 0.85F && before != NOWHERE;
        s.set("daylight", daylight);
        s.set("night", overworldLike ? 1.0F - daylight : 0.0F);
        s.set("dawn", twilight && daylight > previous ? 1 : twilight && daylight == previous ? before.get("dawn") : 0);
        s.set("dusk", twilight && daylight < previous ? 1 : twilight && daylight == previous ? before.get("dusk") : 0);
        s.set("full_moon", level.environmentAttributes().getValue(EnvironmentAttributes.MOON_PHASE, eye) == MoonPhase.FULL_MOON ? 1 : 0);
        s.set("insects", level.environmentAttributes().getValue(EnvironmentAttributes.FIREFLY_BUSH_SOUNDS, eye) ? 1 : 0);
        s.set("eyeblossoms_open", level.environmentAttributes().getValue(EnvironmentAttributes.EYEBLOSSOM_OPEN, eye).toBoolean(false) ? 1 : 0);
        s.set("creaking_active", level.environmentAttributes().getValue(EnvironmentAttributes.CREAKING_ACTIVE, eye) ? 1 : 0);

        Biome here = level.getBiome(at).value();
        Biome.Precipitation falling = here.getPrecipitationAt(at, level.getSeaLevel());
        float rain = level.getRainLevel(1.0F);
        s.set("rain", falling == Biome.Precipitation.RAIN ? rain : 0);
        s.set("snow", falling == Biome.Precipitation.SNOW ? rain : 0);
        s.set("thunder", falling == Biome.Precipitation.NONE ? 0 : level.getThunderLevel(1.0F));
        s.set("temperature", here.getBaseTemperature());

        nameBiomes(s);
        Holder<Biome> under = level.getBiome(at);
        s.set("deep_dark", under.is(Biomes.DEEP_DARK) ? 1 : 0);
        s.set("lush_caves", under.is(Biomes.LUSH_CAVES) ? 1 : 0);
        s.set("dripstone_caves", under.is(Biomes.DRIPSTONE_CAVES) ? 1 : 0);

        nameBlocks(s, blocks);
        // Forty blocks of falling water is a proper waterfall.
        s.set("waterfall", Math.min(1.0F, fallingWater / 40.0F));
        s.set("bell", bell == null ? 0 : 1.0F - (float) Math.sqrt(bell.distSqr(at)) / BELL_REACH);
        hearPortal(level, s, eye, portalBlocks);
        s.centre = at;
        s.landmarks.putAll(seen);
        marked.forEach((block, pos) -> s.landmarks.merge(block, pos, (a, b) -> a.distSqr(at) <= b.distSqr(at) ? a : b));
        findPlaces(level, at, s, s.get("underground") > 0.5F);
        if (s.get("outdoors") < 0.5F) s.opening = findOpening(level, eye);
        s.set("opening", s.opening == null ? 0 : Math.max(0.0F, 1.0F - (float) s.opening.distanceTo(eye) / OPENING_REACH));
        for (var pos : s.landmarks.values()) {
            BlockState state = level.getBlockState(pos);
            if (state.getValueOrElse(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT, false)) s.lit.put(state.getBlock(), pos);
        }
        for (var entity : level.entitiesForRendering()) {
            if (entity == player || entity.distanceToSqr(player) > CREATURE_REACH * CREATURE_REACH) continue;
            if (entity instanceof net.minecraft.world.entity.decoration.ItemFrame frame && !frame.getItem().isEmpty()
                && entity.distanceToSqr(player) <= FRAMED_REACH * FRAMED_REACH) {
                s.framed.merge(frame.getItem().getItem(), entity, (a, b) -> a.distanceToSqr(player) <= b.distanceToSqr(player) ? a : b);
            }
            s.creatures.merge(entity.getType(), entity, (a, b) -> a.distanceToSqr(player) <= b.distanceToSqr(player) ? a : b);
            if (entity.isAlive() && entity.distanceToSqr(player) <= COUNT_REACH * COUNT_REACH
                && !(entity instanceof LivingEntity living && living.isSleeping())) {
                s.awake.merge(entity.getType(), 1, Integer::sum);
            }
        }
        return s;
    }

    /** The biome names, by the convention tags, from whatever land was sampled. */
    private static void nameBiomes(Surroundings s) {
        s.set("forest", s.biome("#" + ConventionalBiomeTags.IS_FOREST.location()));
        s.set("jungle", s.biome("#" + ConventionalBiomeTags.IS_JUNGLE.location()));
        s.set("taiga", s.biome("#" + ConventionalBiomeTags.IS_TAIGA.location()));
        s.set("swamp", s.biome("#" + ConventionalBiomeTags.IS_SWAMP.location()));
        s.set("grassland", s.biome("#" + ConventionalBiomeTags.IS_PLAINS.location()));
        s.set("savanna", s.biome("#" + ConventionalBiomeTags.IS_SAVANNA.location()));
        s.set("desert", s.biome("#" + ConventionalBiomeTags.IS_DESERT.location()));
        s.set("badlands", s.biome("#" + ConventionalBiomeTags.IS_BADLANDS.location()));
        s.set("snowy", s.biome("#" + ConventionalBiomeTags.IS_SNOWY.location()));
        s.set("beach", s.biome("#" + ConventionalBiomeTags.IS_BEACH.location()));
        s.set("ocean", s.biome("#" + ConventionalBiomeTags.IS_OCEAN.location()));
        s.set("river", s.biome("#" + ConventionalBiomeTags.IS_RIVER.location()));
        s.set("peaks", Math.max(s.biome("#" + ConventionalBiomeTags.IS_MOUNTAIN_PEAK.location()), s.biome("#" + ConventionalBiomeTags.IS_WINDSWEPT.location())));
        s.set("pale_garden", s.biome(Biomes.PALE_GARDEN.identifier().toString()));
        s.set("mushroom", s.biome("#" + ConventionalBiomeTags.IS_MUSHROOM.location()));
    }

    /** The block names, from whatever blocks were sampled. */
    private static void nameBlocks(Surroundings s, List<BlockState> blocks) {
        int leaves = 0, water = 0, lava = 0, ice = 0, flowers = 0, crops = 0;
        for (BlockState state : blocks) {
            if (state.is(BlockTags.LEAVES)) leaves++;
            else if (state.getFluidState().is(FluidTags.WATER)) water++;
            else if (state.getFluidState().is(FluidTags.LAVA)) lava++;
            else if (state.is(BlockTags.ICE) || state.is(BlockTags.SNOW)) ice++;
            else if (state.is(BlockTags.FLOWERS)) flowers++;
            else if (state.is(BlockTags.CROPS)) crops++;
        }
        s.set("leaves", share(leaves, blocks.size()));
        s.set("water", share(water, blocks.size()));
        s.set("lava", share(lava, blocks.size()));
        s.set("ice", share(ice, blocks.size()));
        s.set("flowers", share(flowers, blocks.size()));
        s.set("crops", share(crops, blocks.size()));
        int soft = 0;
        for (BlockState state : blocks) {
            if (state.is(BlockTags.WOOL) || state.is(BlockTags.WOOL_CARPETS) || state.is(BlockTags.BEDS)
                || state.is(Blocks.BOOKSHELF) || state.is(Blocks.CHISELED_BOOKSHELF) || state.is(Blocks.HAY_BLOCK)) soft++;
        }
        // Wool, carpet, books and hay soak sound up; a tenth of what is near is a room lined with them.
        s.set("soft", share(soft, blocks.size()));
    }

    /** A portal this far off is still heard, faintly; at this near it is as loud as it gets. */
    private static final float PORTAL_REACH = 16.0F;
    private static final float PORTAL_NEAR = 2.0F;

    /**
     * The nearest portal, its frame, and its far side. The server's view of the far side is used
     * when it sends one for this portal; otherwise the far world is vanilla's guess and its land
     * unknown, so only what is true of that whole world is heard.
     */
    private static void hearPortal(ClientLevel level, Surroundings s, Vec3 eye, List<BlockPos> blocks) {
        PortalViews.FarSide shown = PortalViews.farSide();
        Vec3 middle;
        if (shown != null && shown.sheet().getCenter().distanceTo(eye) <= PORTAL_REACH) {
            middle = shown.sheet().getCenter();
        } else if (!blocks.isEmpty()) {
            double x = 0, y = 0, z = 0;
            for (BlockPos block : blocks) {
                x += block.getX() + 0.5;
                y += block.getY() + 0.5;
                z += block.getZ() + 0.5;
            }
            middle = new Vec3(x / blocks.size(), y / blocks.size(), z / blocks.size());
            shown = null;
        } else {
            return;
        }
        float distance = (float) middle.distanceTo(eye);
        float near = Math.clamp(1.0F - (distance - PORTAL_NEAR) / (PORTAL_REACH - PORTAL_NEAR), 0.0F, 1.0F);
        if (near <= 0.0F) return;

        // The frame: what stands beside the portal's blocks that is not more portal.
        int crying = 0, frame = 0;
        BlockPos.MutableBlockPos beside = new BlockPos.MutableBlockPos();
        for (BlockPos block : blocks) {
            for (net.minecraft.core.Direction side : net.minecraft.core.Direction.values()) {
                BlockState state = level.getBlockState(beside.setWithOffset(block, side));
                if (state.is(Blocks.CRYING_OBSIDIAN)) { crying++; frame++; }
                else if (state.is(Blocks.OBSIDIAN)) frame++;
            }
        }
        float weeping = frame == 0 ? 0.0F : crying / (float) frame;

        Identifier farWorld;
        List<Holder<Biome>> farBiomes = new ArrayList<>();
        List<BlockState> farBlocks = new ArrayList<>();
        if (shown != null) {
            farBiomes.add(shown.biome());
            farBlocks.addAll(shown.blocks());
            farWorld = shown.biome().is(BiomeTags.IS_NETHER) ? Level.NETHER.identifier()
                : shown.biome().is(BiomeTags.IS_END) ? Level.END.identifier() : Level.OVERWORLD.identifier();
        } else if (level.dimension() == Level.NETHER) {
            farWorld = Level.OVERWORLD.identifier();
        } else {
            farWorld = Level.NETHER.identifier();
            level.registryAccess().lookupOrThrow(Registries.BIOME).get(Biomes.NETHER_WASTES).ifPresent(farBiomes::add);
        }

        Surroundings far = new Surroundings(farWorld, farBiomes, farBlocks, List.of(), null);
        far.set("overworld", farWorld.equals(Level.OVERWORLD.identifier()) ? 1 : 0);
        far.set("nether", farWorld.equals(Level.NETHER.identifier()) ? 1 : 0);
        far.set("end", farWorld.equals(Level.END.identifier()) ? 1 : 0);
        for (String shared : new String[] {"daylight", "dawn", "dusk", "full_moon"}) far.set(shared, s.get(shared));
        far.set("night", far.is("overworld") ? 1.0F - s.get("daylight") : 0.0F);
        nameBiomes(far);
        nameBlocks(far, farBlocks);
        for (Surroundings each : new Surroundings[] {s, far}) {
            each.set("portal", near);
            each.set("weeping", weeping);
        }
        s.portal = middle;
        s.far = far;
    }

    /**
     * The nearest bell, and on the way every other block entity's nearest of its kind, into
     * {@code marked}: bells, spawners and suspicious sand are few and small, so they are looked
     * for among the block entities, not sampled.
     */
    private static @Nullable BlockPos nearestBell(ClientLevel level, BlockPos at, Map<Block, BlockPos> marked) {
        int reach = BELL_REACH / 16 + 1;
        ChunkPos centre = ChunkPos.containing(at);
        BlockPos nearest = null;
        double best = (double) BELL_REACH * BELL_REACH;
        for (int cx = centre.x() - reach; cx <= centre.x() + reach; cx++) {
            for (int cz = centre.z() - reach; cz <= centre.z() + reach; cz++) {
                LevelChunk chunk = level.getChunkSource().getChunk(cx, cz, net.minecraft.world.level.chunk.status.ChunkStatus.FULL, false);
                if (chunk == null) continue;
                for (var entry : chunk.getBlockEntities().entrySet()) {
                    Block kind = entry.getValue().getBlockState().getBlock();
                    BlockPos was = marked.get(kind);
                    if (was == null || entry.getKey().distSqr(at) < was.distSqr(at)) marked.put(kind, entry.getKey());
                    if (!(entry.getValue() instanceof BellBlockEntity)) continue;
                    double distance = entry.getKey().distSqr(at);
                    if (distance < best) {
                        best = distance;
                        nearest = entry.getKey();
                    }
                }
            }
        }
        return nearest;
    }
}
