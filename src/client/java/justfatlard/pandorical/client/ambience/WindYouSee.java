package justfatlard.pandorical.client.ambience;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Leaves torn off the trees in the gusts the ambience is sounding, all blowing one way, the way
 * slowly turning: the wind heard and the wind seen are the same wind.
 */
final class WindYouSee {
    private WindYouSee() {}

    /** How far around the player leaves are looked for, and how many tries a full gust gets a tick. */
    private static final int REACH = 12;
    private static final int TRIES = 10;
    private static final RandomSource random = RandomSource.create();

    static void blow(Minecraft client, Surroundings s, int ticks) {
        if (client.level == null || client.player == null || s.is("submerged")) return;
        float gust = s.get("gust");
        if (gust < 0.45F || s.get("leaves") <= 0.0F || s.get("outside") < 0.3F) return;
        // The wind comes round over about ten minutes.
        double heading = ticks / 12000.0 * Math.PI * 2;
        double strength = (gust - 0.45F) * 0.5;
        double vx = Math.cos(heading) * strength, vz = Math.sin(heading) * strength;
        int tries = Math.round(TRIES * (gust - 0.45F) * 2 * s.get("leaves"));
        BlockPos at = client.player.blockPosition();
        BlockPos.MutableBlockPos probe = new BlockPos.MutableBlockPos();
        for (int i = 0; i < tries; i++) {
            probe.set(at.getX() + random.nextInt(REACH * 2 + 1) - REACH, at.getY() + random.nextInt(14) - 4,
                at.getZ() + random.nextInt(REACH * 2 + 1) - REACH);
            BlockState state = client.level.getBlockState(probe);
            if (!state.is(BlockTags.LEAVES) || !client.level.getBlockState(probe.below()).isAir()) continue;
            // Each leaf as its tree drops it: cherry and pale oak their own, the rest tinted as the tree is.
            var tint = client.getBlockColors().getTintSource(state, 0);
            var particle = state.is(net.minecraft.world.level.block.Blocks.CHERRY_LEAVES) ? ParticleTypes.CHERRY_LEAVES
                : state.is(net.minecraft.world.level.block.Blocks.PALE_OAK_LEAVES) ? ParticleTypes.PALE_OAK_LEAVES
                : ColorParticleOption.create(ParticleTypes.TINTED_LEAVES,
                    0xFF000000 | (tint != null ? tint.colorInWorld(state, client.level, probe) : client.level.getBiome(probe).value().getFoliageColor()));
            client.level.addParticle(particle, probe.getX() + random.nextDouble(), probe.getY() - 0.05, probe.getZ() + random.nextDouble(), vx, -0.02, vz);
        }
    }
}
