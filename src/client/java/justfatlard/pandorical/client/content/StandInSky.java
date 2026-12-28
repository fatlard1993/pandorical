package justfatlard.pandorical.client.content;

import java.util.Set;

import justfatlard.pandorical.protocol.BlockSkyConfigS2C;
import net.minecraft.world.level.block.Block;

/** Which of this connection's stand-ins let the sky down through them ({@link BlockSkyConfigS2C}). */
public final class StandInSky {

    private StandInSky() {}

    /** Told by this connection's server, by block id; filled on the network thread. */
    private static volatile Set<String> told = Set.of();

    public static void receive(BlockSkyConfigS2C payload) {
        told = Set.copyOf(payload.blocks());
    }

    public static void forget() {
        told = Set.of();
    }

    /** Has a stand-in do as this server's block does; one kept from another server is put back too. */
    public static void apply(String id, Block block) {
        if (block instanceof DynamicBlock standIn) standIn.letSkyThrough(told.contains(id));
    }
}
