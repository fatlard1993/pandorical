package justfatlard.pandorical.client.entitymodel;

import justfatlard.pandorical.protocol.InhabitS2C;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** The entity this player is being, if the server says they are one, and which of the two is drawn. */
public final class Inhabited {
	private Inhabited() {}

	/** From outside a low mob is looked at from here up, or a glance at the sky puts the view on the ground right behind it. */
	private static final double LOWEST_VIEW = 0.8;
	/** Kept from a ceiling, or the view starts inside it. */
	private static final double HEADROOM = 0.2;

	private static int entityId;
	private static boolean crowded;
	private static boolean givesOffUnseen;

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(InhabitS2C.TYPE,
			(payload, context) -> context.client().execute(() -> entityId = payload.entityId()));
	}

	public static void clear() {
		entityId = 0;
		crowded = false;
	}

	/** Where the view from outside swings about, for one that starts at the eyes. */
	public static Vec3 lookedAtFrom(Vec3 eyes) {
		Entity body = body();
		double up = body == null ? 0 : LOWEST_VIEW - body.getEyeHeight();
		if (up <= 0) return eyes;
		var above = body.level().clip(new ClipContext(eyes, eyes.add(0, up + HEADROOM, 0), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, body));
		return eyes.add(0, Math.max(0, above.getLocation().y - eyes.y - HEADROOM), 0);
	}

	/** Told where the view has come to be: pressed into the one they are, by a wall or the ground, it would show the inside of it. */
	public static void viewedFrom(Vec3 view, boolean outside) {
		Entity body = outside ? body() : null;
		if (body == null) {
			crowded = false;
			return;
		}
		// Most are longer than the square they stand in, a fox by its tail and a horse by its neck.
		double about = Math.min(body.getBbWidth() / 2, 0.5) + 0.3;
		crowded = body.getBoundingBox().inflate(about, 0.5, about).contains(view);
	}

	private static @Nullable Entity body() {
		var level = Minecraft.getInstance().level;
		return entityId == 0 || level == null ? null : level.getEntity(entityId);
	}

	/** Round the tick of whatever is in the level: while it is one hidden so, nothing it gives off is seen either. */
	public static void ticking(@Nullable Entity entity) {
		givesOffUnseen = entity != null && entityId != 0 && entity.getId() == entityId && hidden(entity);
	}

	/** Whether what is about to be given off comes from the one the player looks out of, a blaze's smoke say. */
	public static boolean inTheirEyes() {
		return givesOffUnseen;
	}

	/** Seen from inside, the entity is round the player's own eyes; from outside, it is them. */
	public static boolean hidden(Entity entity) {
		if (entityId == 0) return false;
		Minecraft client = Minecraft.getInstance();
		if (entity.getId() == entityId) return crowded || client.options.getCameraType().isFirstPerson();
		return entity == client.player && entity.level().getEntity(entityId) != null;
	}
}
