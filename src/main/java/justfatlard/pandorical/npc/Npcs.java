package justfatlard.pandorical.npc;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import justfatlard.pandorical.Pandorical;
import justfatlard.pandorical.api.EntityRegistration;
import justfatlard.pandorical.api.NpcApi;
import justfatlard.pandorical.api.PandoricalApi;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityType;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** The NPCs on the server, and the entity type they are. See {@link NpcApi}. */
public final class Npcs implements NpcApi {
	public static final Npcs INSTANCE = new Npcs();

	private Npcs() {}

	public static final Identifier ID = Identifier.fromNamespaceAndPath(Pandorical.MOD_ID, "npc");
	/** What npcd called its NPCs' type before they were Pandorical's; read as {@link #ID}. */
	public static final Identifier LEGACY_ID = Identifier.fromNamespaceAndPath("npcd-justfatlard", "npc");

	private static final Pattern HANDLE = Pattern.compile("[a-z0-9_-]{1,32}");

	/**
	 * A mannequin's type, not an NPC's: on a client the game draws mannequins by their client class,
	 * so the factory builds the game's own client mannequin there, and an {@link Npc} on the server.
	 */
	public static final EntityType<Mannequin> NPC = FabricEntityType.Builder.<Mannequin>createLiving((type, level) -> level.isClientSide()
				? Mannequin.create(type, level)
				: new Npc(type, level), MobCategory.MISC,
			living -> living.defaultAttributes(LivingEntity::createLivingAttributes))
		.sized(EntityTypes.MANNEQUIN.getWidth(), EntityTypes.MANNEQUIN.getHeight())
		.eyeHeight(EntityTypes.MANNEQUIN.getDimensions().eyeHeight())
		.clientTrackingRange(EntityTypes.MANNEQUIN.clientTrackingRange())
		.build(ResourceKey.create(Registries.ENTITY_TYPE, ID));

	/** A player right-clicked an NPC. Listeners run before its program's on click. */
	public static final Event<Interact> INTERACT = EventFactory.createArrayBacked(Interact.class,
		listeners -> (npc, player) -> {
			for (Interact listener : listeners) {
				InteractionResult result = listener.interact(npc, player);
				if (result != InteractionResult.PASS) return result;
			}
			return InteractionResult.PASS;
		});

	private static final Event<Load> LOAD = EventFactory.createArrayBacked(Load.class,
		listeners -> npc -> {
			for (Load listener : listeners) listener.loaded(npc);
		});

	private static final Event<Removed> REMOVED = EventFactory.createArrayBacked(Removed.class,
		listeners -> npc -> {
			for (Removed listener : listeners) listener.removed(npc);
		});

	private static final Map<String, Npc> LOADED = new HashMap<>();

	@Override
	public Event<Interact> interact() {
		return INTERACT;
	}

	@Override
	public Event<Load> load() {
		return LOAD;
	}

	@Override
	public Event<Removed> removed() {
		return REMOVED;
	}

	@Override
	public boolean isValidHandle(String handle) {
		return HANDLE.matcher(handle).matches();
	}

	@Override
	public Npc create(ServerLevel level, Vec3 pos, float yaw, String handle, @Nullable UUID owner) {
		if (!isValidHandle(handle)) throw new IllegalArgumentException("Not a handle: " + handle);
		if (where(level.getServer(), handle).isPresent()) throw new IllegalArgumentException("Taken: " + handle);
		if (!(NPC.create(level, EntitySpawnReason.COMMAND) instanceof Npc npc)) throw new IllegalStateException("The NPC type made no NPC");
		npc.snapTo(pos.x, pos.y, pos.z, yaw, 0F);
		npc.setYHeadRot(yaw);
		npc.setYBodyRot(yaw);
		npc.setHandle(handle);
		npc.setOwner(owner);
		npc.setShownName(Component.literal(handle));
		level.addFreshEntity(npc);
		return npc;
	}

	@Override
	public Optional<Npc> find(MinecraftServer server, String handle) {
		return Optional.ofNullable(LOADED.get(handle));
	}

	@Override
	public Optional<NpcIndex.Entry> where(MinecraftServer server, String handle) {
		return NpcIndex.of(server).get(handle);
	}

	@Override
	public Collection<NpcIndex.Entry> all(MinecraftServer server) {
		return List.copyOf(NpcIndex.of(server).all());
	}

	@Override
	public long ownedBy(MinecraftServer server, UUID owner) {
		return NpcIndex.of(server).ownedBy(owner);
	}

	@Override
	public Collection<Npc> loaded() {
		return List.copyOf(LOADED.values());
	}

	@Override
	public void remove(Npc npc) {
		npc.stop();
		npc.discard();
	}

	public static void register() {
		Registry.register(BuiltInRegistries.ENTITY_TYPE, ID, NPC);
		PandoricalApi.content().registerEntity(NPC, new EntityRegistration()
			.base(EntityTypes.MANNEQUIN)
			.vanillaFallback());

		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Npc npc) loaded(level, npc);
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof Npc npc) unloaded(level, npc);
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			LOADED.clear();
			NpcSkins.forgetAll();
		});
	}

	private static void loaded(ServerLevel level, Npc npc) {
		NpcIndex index = NpcIndex.of(level.getServer());
		Optional<NpcIndex.Entry> known = index.get(npc.getHandle());
		// Summoned without a handle, or a copy of one whose handle is already someone else's.
		if (!INSTANCE.isValidHandle(npc.getHandle()) || known.isPresent() && !known.get().id().equals(npc.getUUID())) {
			String was = npc.getHandle();
			npc.setHandle(freeHandle(index, INSTANCE.isValidHandle(was) ? was : "npc"));
			if (!npc.hasCustomName()) npc.setShownName(Component.literal(npc.getHandle()));
			if (!was.isEmpty()) {
				Pandorical.LOGGER.warn("[{}] NPC handle {} was taken; this NPC is now {}", Pandorical.MOD_ID, was, npc.getHandle());
			}
		}
		index.put(npc);
		LOADED.put(npc.getHandle(), npc);
		npc.setLoaded(true);
		LOAD.invoker().loaded(npc);
	}

	private static void unloaded(ServerLevel level, Npc npc) {
		npc.setLoaded(false);
		LOADED.remove(npc.getHandle(), npc);
		NpcIndex index = NpcIndex.of(level.getServer());
		Entity.RemovalReason reason = npc.getRemovalReason();
		if (reason != null && reason.shouldDestroy()) {
			index.remove(npc);
			try {
				REMOVED.invoker().removed(npc);
			} catch (RuntimeException e) {
				Pandorical.LOGGER.error("[{}] A listener to NPC {} leaving threw", Pandorical.MOD_ID, npc.getHandle(), e);
			}
		}
		else if (index.get(npc.getHandle()).map(entry -> entry.id().equals(npc.getUUID())).orElse(true)) index.put(npc);
	}

	private static String freeHandle(NpcIndex index, String base) {
		String stem = base.length() > 28 ? base.substring(0, 28) : base;
		for (int n = 2; ; n++) {
			String candidate = stem + "-" + n;
			if (index.get(candidate).isEmpty()) return candidate;
		}
	}
}
