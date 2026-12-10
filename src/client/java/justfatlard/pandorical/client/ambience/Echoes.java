package justfatlard.pandorical.client.ambience;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * A loud sound comes back off a cliff: out in the open, with a tall face of rock some way off, an
 * explosion, a bell, a goat horn or thunder answers once from the face, later and duller. Only a
 * real sound echoes, so the echo never says anything that isn't so. Indoors and underground the
 * room's own echo does this.
 */
final class Echoes {
    private Echoes() {}

    /** The sounds loud enough to come back, by path in the game's own namespace, each a prefix. */
    private static final List<String> LOUD = List.of("entity.generic.explode", "block.bell.use", "item.goat_horn.sound",
        "entity.lightning_bolt.thunder", "entity.firework_rocket.blast", "entity.firework_rocket.large_blast", "event.raid.horn");
    private static final double REACH = 96.0;
    private static final double NEAREST_FACE = 16.0;
    private static final double HEARD_FROM = 128.0;
    private static final int DIRECTIONS = 16;
    /** Blocks a second sound travels in the game, as the vanilla thunder delay has it. */
    private static final double SPEED_OF_SOUND = 343.0;
    private static final float LOUDNESS = 0.4F;
    private static final float DULLED = 0.35F;
    private static final int RESTING_TICKS = 5;
    private static long lastEcho = Long.MIN_VALUE;

    /** On the game thread, as the game starts a sound: an echo of it, if it is loud and a face is there to answer. */
    static void heard(SoundInstance instance) {
        if (!Acoustics.active() || instance instanceof AmbienceSound || instance.isRelative()) return;
        Identifier id = instance.getIdentifier();
        if (!id.getNamespace().equals(Identifier.DEFAULT_NAMESPACE) || LOUD.stream().noneMatch(id.getPath()::startsWith)) return;
        Minecraft client = Minecraft.getInstance();
        var level = client.level;
        if (level == null || client.player == null || level.getGameTime() - lastEcho < RESTING_TICKS) return;
        Vec3 ear = client.gameRenderer.mainCamera().position();
        Vec3 from = new Vec3(instance.getX(), instance.getY(), instance.getZ());
        double heard = from.distanceTo(ear);
        if (heard > HEARD_FROM || !level.canSeeSky(BlockPos.containing(ear))) return;
        Vec3 face = null;
        double nearest = Double.MAX_VALUE;
        for (int i = 0; i < DIRECTIONS; i++) {
            double angle = i * Math.PI * 2 / DIRECTIONS;
            Vec3 toward = ear.add(Math.cos(angle) * REACH, 0, Math.sin(angle) * REACH);
            var hit = level.clip(new ClipContext(ear, toward, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, client.player));
            if (hit.getType() != HitResult.Type.BLOCK) continue;
            double distance = hit.getLocation().distanceTo(ear);
            if (distance < NEAREST_FACE || distance >= nearest) continue;
            // A cliff, not a tree trunk or a fence: rock four and eight blocks up the face as well.
            BlockPos at = hit.getBlockPos();
            if (!level.getBlockState(at.above(4)).isSolidRender() || !level.getBlockState(at.above(8)).isSolidRender()) continue;
            nearest = distance;
            face = hit.getLocation();
        }
        if (face == null) return;
        lastEcho = level.getGameTime();
        double further = from.distanceTo(face) + face.distanceTo(ear) - heard;
        int late = Math.max(3, (int) Math.round(further / SPEED_OF_SOUND * 20));
        float loud = Math.min(1.0F, Sounding.askedVolume(instance)) * LOUDNESS * (float) (1.0 - heard / HEARD_FROM) * (float) (1.0 - nearest / REACH * 0.5);
        client.getSoundManager().playDelayed(new AmbienceSound.Voice(null, id, instance.getSource(), loud, Sounding.askedPitch(instance), 0,
            SoundInstance.Attenuation.NONE, face.x, face.y, face.z, false,
            new AmbienceSound.Tone(DULLED, 1.0F, 0.0F), AmbienceSound.Shape.PLAIN), late);
    }
}
