package justfatlard.pandorical.client.ambience;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.hurtingprojectile.AbstractHurtingProjectile;
import net.minecraft.world.phys.Vec3;

/**
 * An arrow, a trident or a fireball that passes close by whistles as it goes: air torn past, moving
 * with it, so it rises coming and falls going. Only a real one in flight, and not the player's own.
 */
final class Flights {
    private Flights() {}

    private static final Identifier AIR = Identifier.withDefaultNamespace("item.elytra.flying");
    /** Closer than this at its nearest, it is heard. */
    private static final double PASSING = 3.5;
    /** Its nearest no more than this many ticks off. */
    private static final double SOON = 6.0;
    /** Slower than this, in blocks a tick, it is falling or stuck, not flying. */
    private static final double FLYING = 0.6;
    private static final double LOOKED_FOR = 32.0;
    private static final Set<Integer> heard = new HashSet<>();

    /** Each tick, the ambience on and the setting with it. */
    static void watch(Minecraft client, Player player, float master) {
        var level = client.level;
        if (level == null) return;
        if (level.getGameTime() % 100 == 0) heard.removeIf(id -> level.getEntity(id) == null);
        Vec3 ear = player.getEyePosition();
        for (Entity entity : level.entitiesForRendering()) {
            if (!(entity instanceof AbstractArrow || entity instanceof AbstractHurtingProjectile)) continue;
            if (heard.contains(entity.getId()) || ((Projectile) entity).getOwner() == player) continue;
            Vec3 at = entity.position();
            if (at.distanceToSqr(ear) > LOOKED_FOR * LOOKED_FOR) continue;
            Vec3 moving = at.subtract(entity.xo, entity.yo, entity.zo);
            double speed = moving.length();
            if (speed < FLYING) continue;
            // When it is nearest, and how near: where its straight line passes the ear.
            Vec3 toEar = ear.subtract(at);
            double when = toEar.dot(moving) / (speed * speed);
            if (when < 0 || when > SOON) continue;
            double nearest = toEar.subtract(moving.scale(when)).length();
            if (nearest > PASSING) continue;
            heard.add(entity.getId());
            float loud = master * (0.25F + 0.5F * (float) (1.0 - nearest / PASSING));
            float pitch = (float) Math.clamp(1.2 + speed * 0.15, 1.2, 2.2);
            int lasts = (int) Math.ceil(when) + 8;
            client.getSoundManager().play(new AmbienceSound.Voice(null, AIR, SoundSource.NEUTRAL, loud, pitch, 0,
                SoundInstance.Attenuation.NONE, at.x, at.y, at.z, false,
                new AmbienceSound.Tone(0.7F, 0.4F, Ambience.random.nextFloat() * 0.8F),
                new AmbienceSound.Shape(lasts, Math.max(1, (int) when - 1), 6, moving.x, moving.y, moving.z)));
        }
    }
}
