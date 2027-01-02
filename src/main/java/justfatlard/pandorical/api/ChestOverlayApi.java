package justfatlard.pandorical.api;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;

import java.util.Collection;

/**
 * Particular chests, or other blocks, drawn with a different texture, per player.
 *
 * <p>The texture is a sprite id in the vanilla chests atlas, with no extension and no
 * {@code _left}/{@code _right} suffix: the client appends those for each half of a double
 * chest. Shipping {@code assets/<yourmod>/textures/entity/chest/<name>.png},
 * {@code <name>_left.png} and {@code <name>_right.png} is the whole registration.
 *
 * <p><b>The id keeps the atlas's directory prefix:</b> {@code <yourmod>:entity/chest/<name>},
 * not {@code <yourmod>:<name>}. A bare name draws missing-texture magenta and nothing else
 * complains. Vanilla's are the same, e.g. {@code minecraft:entity/chest/christmas}.
 *
 * <p><b>Any other block</b> wears a look instead: an id that does not start with {@code entity/}, such as
 * {@code <yourmod>:block/barrel/red}, names a folder of the blocks atlas, and each of the block's own
 * textures is swapped for the one of the same name in it ({@code .../red/barrel_side.png}), however the
 * block is turned. A texture the folder lacks is left as it is. The block has to be named, once, by
 * shipping {@code assets/<its namespace>/pandorical/repainted/<block>.json} holding {@code {}}. A chest's
 * mark and a block's look do not replace each other; {@link #remove} takes both. Clients older than
 * 15.65.0 draw the block as it is.
 *
 * <p>Positions are in the world the player is in when they arrive, and the client draws
 * them only there, keeping each world's marks for when the player comes back.
 *
 * <p>Nothing is persisted or kept across a reconnect: send marks again each session, from
 * {@link PandoricalApi#onPlayerReady}. Players without the {@code "chest_overlays"} capability
 * are sent nothing.
 */
public interface ChestOverlayApi {
    /**
     * Replace everything this player has marked with {@code texture}. Positions
     * marked with a different texture are left alone.
     */
    void replace(ServerPlayer player, Identifier texture, Collection<BlockPos> positions);

    void add(ServerPlayer player, Identifier texture, Collection<BlockPos> positions);

    /** Whatever texture they were carrying. */
    void remove(ServerPlayer player, Collection<BlockPos> positions);
}
