package justfatlard.pandorical.client.content;

import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import justfatlard.pandorical.Pandorical;
import justfatlard.pandorical.protocol.BlockSoundsConfigS2C;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.sounds.BlockSoundSet;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The real sound sets of the server's blocks, worn by their stand-ins.
 *
 * <p>A stand-in is built from its base block's settings and so sounds of the base; the server sends
 * the real block's sets where they differ ({@link BlockSoundsConfigS2C}), and every lookup of a
 * stand-in state's set answers with them (see {@code StandInSoundMixin}). Kept per connection:
 * stand-ins outlive it in the registry, and the next server may sound them otherwise or not at all.
 */
public final class StandInSounds {

    private StandInSounds() {}

    /** Told by this connection's server, by block id; filled on the network thread. */
    private static volatile Map<String, BlockSoundsConfigS2C.Entry> told = Map.of();

    /** What each stand-in state sounds of now. Replaced whole, never changed, so any thread may read it. */
    private static volatile Map<BlockState, Optional<ResourceKey<BlockSoundSet>>> worn = Map.of();

    /** Blocks this client built as stand-ins, which may wear a server's sounds; the client's own blocks never do. */
    private static final Set<Block> standIns = Collections.newSetFromMap(Collections.synchronizedMap(new IdentityHashMap<>()));

    public static void receive(BlockSoundsConfigS2C payload) {
        Map<String, BlockSoundsConfigS2C.Entry> byId = new HashMap<>();
        for (var entry : payload.blocks()) byId.put(entry.block(), entry);
        told = Map.copyOf(byId);
    }

    /** A connection is starting or over: what the last server said no longer holds. */
    public static void forget() {
        told = Map.of();
        worn = Map.of();
    }

    /** The block was built here to stand in for the server's. */
    public static void builtStandIn(Block block) {
        standIns.add(block);
    }

    public static boolean isStandIn(Block block) {
        return standIns.contains(block);
    }

    /** Has a stand-in wear what this connection's server said it sounds of, if anything. */
    public static void wear(String id, Block block) {
        if (!isStandIn(block)) return;
        var entry = told.get(id);
        if (entry == null) return;
        wear(block, entry);
    }

    /**
     * Has the block's states sound of the entry's sets. Public so a gametest can dress a block it
     * did not build; the client's own path only dresses stand-ins.
     */
    public static synchronized void wear(Block block, BlockSoundsConfigS2C.Entry entry) {
        List<BlockState> states = block.getStateDefinition().getPossibleStates();
        if (!entry.perState().isEmpty() && entry.perState().size() != states.size()) {
            Pandorical.LOGGER.warn("Sounds for {} cover {} states, not its {}: it keeps its base's sounds",
                block, entry.perState().size(), states.size());
            return;
        }
        Map<BlockState, Optional<ResourceKey<BlockSoundSet>>> next = new IdentityHashMap<>(worn);
        for (int i = 0; i < states.size(); i++) {
            String sound = entry.setOf(i);
            if (sound == null) continue;
            if (sound.isEmpty()) {
                next.put(states.get(i), Optional.empty());
                continue;
            }
            Identifier id = Identifier.tryParse(sound);
            if (id == null) continue;
            next.put(states.get(i), Optional.of(ResourceKey.create(Registries.BLOCK_SOUND_SET, id)));
        }
        worn = Collections.unmodifiableMap(next);
    }

    /** Takes a block's states back to their own sounds. For a gametest that dressed one. */
    public static synchronized void undress(Block block) {
        Map<BlockState, Optional<ResourceKey<BlockSoundSet>>> next = new IdentityHashMap<>(worn);
        for (BlockState state : block.getStateDefinition().getPossibleStates()) next.remove(state);
        worn = Collections.unmodifiableMap(next);
    }

    /** The set a state sounds of in place of its own, or null to keep its own. */
    public static Optional<ResourceKey<BlockSoundSet>> of(BlockState state) {
        Map<BlockState, Optional<ResourceKey<BlockSoundSet>>> now = worn;
        if (now.isEmpty()) return null;
        return now.get(state);
    }
}
