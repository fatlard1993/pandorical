package justfatlard.pandorical.client.entitymodel;

import justfatlard.pandorical.protocol.InhabitS2C;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;

/** The entity this player is being, if the server says they are one, and which of the two is drawn. */
public final class Inhabited {
	private Inhabited() {}

	private static int entityId;
	private static boolean givesOffUnseen;

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(InhabitS2C.TYPE,
			(payload, context) -> context.client().execute(() -> entityId = payload.entityId()));
	}

	public static void clear() {
		entityId = 0;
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
		if (entity.getId() == entityId) return client.options.getCameraType().isFirstPerson();
		return entity == client.player && entity.level().getEntity(entityId) != null;
	}
}
