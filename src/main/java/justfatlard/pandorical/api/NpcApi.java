package justfatlard.pandorical.api;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import justfatlard.pandorical.npc.Npc;
import justfatlard.pandorical.npc.NpcIndex;
import net.fabricmc.fabric.api.event.Event;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Non-player characters: somebody a mod can put in the world and count on finding there. An NPC
 * never despawns, takes no hurt but {@code /kill} and the void, cannot be shoved, and goes by a
 * handle unique on the server, so a quest can send a player to one and know they will be there.
 * What it can be told to do (walk, turn, say, run a program) is on {@link Npc} and
 * {@link justfatlard.pandorical.npc.Task}; what it wears is {@link justfatlard.pandorical.npc.Skin}.
 *
 * <pre>{@code
 * Npc guide = PandoricalApi.npcs().create(level, pos, 0F, "guide", null);
 * guide.setShownName(Component.literal("The Guide"));
 * guide.setSkin(new Skin.OfPlayer("Notch"));
 * guide.then(Task.walk(door));
 * guide.then(Task.say(Component.literal("This way.")));
 *
 * PandoricalApi.npcs().interact().register((npc, player) -> {
 *     if (!npc.getHandle().equals("guide")) return InteractionResult.PASS;
 *     npc.now(Task.lookAt(player));
 *     return InteractionResult.SUCCESS;
 * });
 * }</pre>
 *
 * <p>Vanilla clients see an NPC as the game's mannequin wearing its skin; Pandorical clients see its
 * model or disguise too. A mod that keeps NPCs of its own across restarts finds them again by
 * handle, or listens to {@link #load}, since an NPC's queued tasks are not saved. Server thread.
 */
public interface NpcApi {

	@FunctionalInterface
	interface Interact {
		/** PASS lets the next listener, then the NPC's program, answer. */
		InteractionResult interact(Npc npc, ServerPlayer player);
	}

	@FunctionalInterface
	interface Load {
		void loaded(Npc npc);
	}

	@FunctionalInterface
	interface Removed {
		void removed(Npc npc);
	}

	/** A player right-clicked an NPC. Listeners run before its program's on click. */
	Event<Interact> interact();

	/** An NPC came into the world: made, or loaded with its chunk. Its queue is empty. */
	Event<Load> load();

	/** An NPC left the world for good: removed, killed, or discarded. Its handle is free again. */
	Event<Removed> removed();

	/** Lower case letters, digits, {@code _} and {@code -}, up to 32 of them. */
	boolean isValidHandle(String handle);

	/**
	 * Makes an NPC and puts it in the world.
	 *
	 * @param handle see {@link #isValidHandle}; unique on the server
	 * @param owner  the player directing it, whose rights its program works with, or null for one
	 *               only ops and mods direct, which opens only what is open to everyone
	 * @throws IllegalArgumentException if the handle is malformed or taken
	 */
	Npc create(ServerLevel level, Vec3 pos, float yaw, String handle, @Nullable UUID owner);

	/** The NPC by handle, if it is loaded. */
	Optional<Npc> find(MinecraftServer server, String handle);

	/** Where the NPC by this handle is, or was when its chunk last unloaded. */
	Optional<NpcIndex.Entry> where(MinecraftServer server, String handle);

	/** Every NPC on the server, loaded or not, as last seen. */
	Collection<NpcIndex.Entry> all(MinecraftServer server);

	/** How many NPCs this player made that are still in the world. */
	long ownedBy(MinecraftServer server, UUID owner);

	Collection<Npc> loaded();

	/** Takes the NPC out of the world for good, and frees its handle. */
	void remove(Npc npc);
}
