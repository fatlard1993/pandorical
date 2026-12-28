package justfatlard.pandorical.screen;

import justfatlard.pandorical.Pandorical;
import justfatlard.pandorical.api.Capabilities;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.PandoricalMenuProvider;
import justfatlard.pandorical.api.ScreenApi;
import justfatlard.pandorical.api.Viewport;
import justfatlard.pandorical.protocol.CloseScreenS2C;
import justfatlard.pandorical.protocol.ComponentUpdate;
import justfatlard.pandorical.protocol.HushScreenS2C;
import justfatlard.pandorical.protocol.MapTileS2C;
import justfatlard.pandorical.protocol.OpenScreenS2C;
import justfatlard.pandorical.protocol.ScreenActionC2S;
import justfatlard.pandorical.protocol.UpdateScreenS2C;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.crafting.display.RecipeDisplayId;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

public final class ScreenRegistry implements ScreenApi {
	public static final ScreenRegistry INSTANCE = new ScreenRegistry();

	private static final int MAX_ACTION_DATA_ENTRIES = 32;
	private static final int MAX_ACTION_STRING_LENGTH = 1024;

	/** @param atTheDoor opened while the player was locked out, so meant for somebody who is */
	private record ScreenContext(String screenType, String screenId, boolean atTheDoor) {}

	private final Map<UUID, ScreenContext> playerScreens = new ConcurrentHashMap<>();

	private final Map<String, Map<String, BiConsumer<ServerPlayer, Map<String, String>>>> actionHandlers = new ConcurrentHashMap<>();
	private final Map<String, BiConsumer<ServerPlayer, Map<String, String>>> fallbackHandlers = new ConcurrentHashMap<>();
	private final Map<String, Consumer<ServerPlayer>> closeHandlers = new ConcurrentHashMap<>();
	private final Map<String, ScreenApi.SlotChangeHandler> slotChangeHandlers = new ConcurrentHashMap<>();
	private final Map<String, ScreenApi.PlaceRecipeHandler> placeRecipeHandlers = new ConcurrentHashMap<>();
	private final Map<String, Consumer<ServerPlayer>> containerRemovedHandlers = new ConcurrentHashMap<>();

	private ScreenRegistry() {}

	public String openScreenId(UUID playerUuid) {
		return getPlayerScreenId(playerUuid);
	}

	public void forgetPlayer(UUID playerUuid) {
		playerScreens.remove(playerUuid);
	}

	private void setPlayerScreen(ServerPlayer player, String screenType, String screenId) {
		playerScreens.put(player.getUUID(), new ScreenContext(screenType, screenId, PandoricalApi.isLockedOut(player)));
	}

	private String getPlayerScreenType(UUID playerUuid) {
		ScreenContext ctx = playerScreens.get(playerUuid);
		return ctx != null ? ctx.screenType() : null;
	}

	private String getPlayerScreenId(UUID playerUuid) {
		ScreenContext ctx = playerScreens.get(playerUuid);
		return ctx != null ? ctx.screenId() : null;
	}

	private void clearPlayerScreen(UUID playerUuid) {
		playerScreens.remove(playerUuid);
	}

	/**
	 * Only while {@code screenId} is still the open one: {@code openMenu} closes the previous
	 * container after the incoming screen has registered, so the old removed-callback runs while
	 * {@link #playerScreens} holds the new screen. Screen ids are unique per open.
	 */
	private void clearPlayerScreen(UUID playerUuid, String screenId) {
		playerScreens.computeIfPresent(playerUuid,
			(uuid, ctx) -> ctx.screenId().equals(screenId) ? null : ctx);
	}

	/** A screen the client would refuse is not sent: the refusal would disconnect the player. */
	private static boolean refusedToSend(ServerPlayer player, OpenScreenS2C screen) {
		String refused = screen.refusal();
		if (refused == null) return false;
		Pandorical.LOGGER.error("Screen '{}' was not sent to {}, who would be disconnected by it: {}",
			screen.screenType(), player.getName().getString(), refused);
		return true;
	}

	@Override
	public void open(ServerPlayer player, OpenScreenS2C screen) {
		if (!PandoricalApi.hasCapability(player, Capabilities.SCREENS)) {
			Pandorical.LOGGER.debug("Cannot open screen for {} — client lacks 'screens' capability",
				player.getName().getString());
			return;
		}
		if (screen.container().isPresent()) {
			Pandorical.LOGGER.warn(
				"Screen '{}' has a container definition but was opened with open() instead of openContainer() — " +
				"container slots will not work. Use openContainer() for screens with inventory slots.",
				screen.screenType());
		}
		if (refusedToSend(player, screen)) return;
		setPlayerScreen(player, screen.screenType(), screen.screenId());
		ServerPlayNetworking.send(player, screen);
		hush(player, screen);
	}

	/**
	 * After the screen, so the client has it by the time it hears which one hushes. Never on the
	 * screen's own payload: a client from before the hush would be disconnected by the field.
	 */
	private static void hush(ServerPlayer player, OpenScreenS2C screen) {
		if (screen.hushOtherSounds() && ServerPlayNetworking.canSend(player, HushScreenS2C.TYPE)) {
			ServerPlayNetworking.send(player, new HushScreenS2C(screen.screenId()));
		}
	}

	@Override
	public void openContainer(ServerPlayer player, OpenScreenS2C screen,
			Container serverContainer, Set<Integer> readOnlySlots) {
		if (!PandoricalApi.hasCapability(player, Capabilities.SCREENS)) {
			Pandorical.LOGGER.debug("Cannot open container for {} — client lacks 'screens' capability",
				player.getName().getString());
			return;
		}
		if (refusedToSend(player, screen)) return;
		// Close first, or the old screen's removed-handler runs against the new screen's
		// per-player state (see clearPlayerScreen(UUID, String)).
		if (player.containerMenu instanceof PandoricalMenu) {
			player.closeContainer();
		}

		setPlayerScreen(player, screen.screenType(), screen.screenId());

		// Before openMenu: the client matches the incoming menu against this definition.
		ServerPlayNetworking.send(player, screen);
		hush(player, screen);

		String screenType = screen.screenType();
		String openedScreenId = screen.screenId();
		int slotCount = screen.container().map(c -> c.slotCount()).orElse(0);
		player.openMenu(new PandoricalMenuProvider(screen, serverContainer, readOnlySlots,
			() -> {
				SlotChangeHandler handler = slotChangeHandlers.get(screenType);
				if (handler != null) {
					for (int i = 0; i < slotCount; i++) {
						handler.onSlotChange(player, i, serverContainer.getItem(i));
					}
				}
			},
			() -> {
				Consumer<ServerPlayer> handler = containerRemovedHandlers.get(screenType);
				if (handler != null) handler.accept(player);
				clearPlayerScreen(player.getUUID(), openedScreenId);
			}
		));
	}

	@Override
	public void update(ServerPlayer player, String screenId, List<ComponentUpdate> updates) {
		if (!PandoricalApi.isAvailable(player)) return;

		// The client silently drops an update for any other screen id.
		String open = getPlayerScreenId(player.getUUID());
		if (open != null && !open.equals(screenId)) {
			Pandorical.LOGGER.warn(
				"Screen update addressed to '{}' but {} has screen id '{}' open (type '{}') — "
					+ "the client would drop this. Pass the id from ScreenBuilder.screenId(), "
					+ "not the screen type.",
				screenId, player.getName().getString(), open,
				getPlayerScreenType(player.getUUID()));
			return;
		}

		ServerPlayNetworking.send(player, new UpdateScreenS2C(screenId, updates));
	}

	@Override
	public boolean takesTiles(ServerPlayer player) {
		return ServerPlayNetworking.canSend(player, MapTileS2C.TYPE);
	}

	@Override
	public void sendTile(ServerPlayer player, String screenId, String componentId, int level, int x, int y, byte[] png) {
		if (!screenId.equals(getPlayerScreenId(player.getUUID())) || !takesTiles(player)) return;
		if (png.length > MapTileS2C.MAX_BYTES) {
			Pandorical.LOGGER.warn("A map picture of {} bytes at {}/{}/{} was not sent: the most is {}", png.length, level, x, y, MapTileS2C.MAX_BYTES);
			return;
		}
		ServerPlayNetworking.send(player, new MapTileS2C(screenId, componentId, level, x, y, png));
	}

	/**
	 * Close a screen, named either by its id or by its type.
	 *
	 * <p>Both are taken because the type is what callers reach for and nothing stopped them. A
	 * ScreenBuilder is constructed from a type and gives itself a random id unless one is set, so
	 * {@code close(player, TYPE)} named a screen that did not exist: the tracking check compared a
	 * type against a uuid and failed, and the packet carried an id the open screen did not have,
	 * so the client kept it open. It failed silently and it looked exactly like a dead button -
	 * four screens across two mods were written this way, which makes it the API's fault and not
	 * theirs.
	 */
	@Override
	public void close(ServerPlayer player, String screenIdOrType) {
		if (!PandoricalApi.isAvailable(player)) return;
		// A screen opened since must keep its tracking.
		ScreenContext current = playerScreens.get(player.getUUID());
		boolean mine = current != null
			&& (screenIdOrType.equals(current.screenId()) || screenIdOrType.equals(current.screenType()));
		if (mine) {
			// Close the server-side menu too, or its removed-callback never runs and its items
			// are stranded. removed() clears the tracking.
			if (player.containerMenu instanceof PandoricalMenu) {
				player.closeContainer();
			} else {
				clearPlayerScreen(player.getUUID());
			}
		}
		// The id the client knows it by, which is the only thing it will match against.
		ServerPlayNetworking.send(player, new CloseScreenS2C(mine ? current.screenId() : screenIdOrType));
	}

	@Override
	public void onAction(String screenType, String componentId, BiConsumer<ServerPlayer, Map<String, String>> handler) {
		actionHandlers.computeIfAbsent(screenType, k -> new ConcurrentHashMap<>()).put(componentId, handler);
	}

	@Override
	public void onClose(String screenType, Consumer<ServerPlayer> handler) {
		closeHandlers.put(screenType, handler);
	}

	@Override
	public void onActionFallback(String screenType, BiConsumer<ServerPlayer, Map<String, String>> handler) {
		fallbackHandlers.put(screenType, handler);
	}

	@Override
	public void onSlotChange(String screenType, SlotChangeHandler handler) {
		slotChangeHandlers.put(screenType, handler);
	}

	@Override
	public void onPlaceRecipe(String screenType, PlaceRecipeHandler handler) {
		placeRecipeHandlers.put(screenType, handler);
	}

	@Override
	public void onContainerRemoved(String screenType, Consumer<ServerPlayer> handler) {
		containerRemovedHandlers.put(screenType, handler);
	}

	@Override
	public Viewport viewport(ServerPlayer player) {
		return Viewports.of(player);
	}

	/**
	 * A string from a client, made safe to put in a log line.
	 *
	 * <p>The console is read by a person deciding what happened, and a value with newlines in it
	 * can write whole lines of its own: a player able to type their own "issued server command"
	 * entry can make the log say anything. Line breaks out, length capped, one line stays one line.
	 */
	private static String forLog(String value) {
		if (value == null) return "null";
		String flat = value.replaceAll("[\\p{Cntrl}]", "?");
		return flat.length() <= 96 ? flat : flat.substring(0, 96) + "...";
	}

	public void handleAction(ServerPlayer player, ScreenActionC2S action) {
		String screenType = getPlayerScreenType(player.getUUID());
		if (screenType == null) return;

		String expectedScreenId = getPlayerScreenId(player.getUUID());
		if (expectedScreenId != null && !expectedScreenId.equals(action.screenId())) {
			Pandorical.LOGGER.warn(
				"Player {} sent action for screen '{}' but has screen '{}' open — ignoring",
				player.getName().getString(), forLog(action.screenId()), expectedScreenId);
			return;
		}

		ScreenContext open = playerScreens.get(player.getUUID());
		if (open != null && !open.atTheDoor() && !"close".equals(action.action()) && PandoricalApi.isLockedOut(player)) return;

		if (action.data().size() > MAX_ACTION_DATA_ENTRIES) {
			Pandorical.LOGGER.warn(
				"Player {} sent action with {} data entries (max {}) — ignoring",
				player.getName().getString(), action.data().size(), MAX_ACTION_DATA_ENTRIES);
			return;
		}
		for (var entry : action.data().entrySet()) {
			if (entry.getKey().length() > MAX_ACTION_STRING_LENGTH || entry.getValue().length() > MAX_ACTION_STRING_LENGTH) {
				Pandorical.LOGGER.warn(
					"Player {} sent action with oversized data — ignoring",
					player.getName().getString());
				return;
			}
		}

		if ("close".equals(action.action())) {
			Consumer<ServerPlayer> closeHandler = closeHandlers.get(screenType);
			if (closeHandler != null) closeHandler.accept(player);
			clearPlayerScreen(player.getUUID());
			return;
		}

		// A reserved id owned by no component, so checked before the component handlers.
		if (ScreenApi.PLACE_RECIPE_COMPONENT.equals(action.componentId())) {
			PlaceRecipeHandler placer = placeRecipeHandlers.get(screenType);
			if (placer == null) return;

			int displayIndex;
			try {
				displayIndex = Integer.parseInt(
					action.data().getOrDefault(ScreenApi.PLACE_RECIPE_DATA_RECIPE, ""));
			} catch (NumberFormatException e) {
				return;
			}

			var server = player.level().getServer();
			if (server == null) return;
			var info = server.getRecipeManager().getRecipeFromDisplay(new RecipeDisplayId(displayIndex));
			if (info == null) return;

			placer.placeRecipe(player, info.parent(),
				Boolean.parseBoolean(action.data().get(ScreenApi.PLACE_RECIPE_DATA_ALL)));
			return;
		}

		Map<String, BiConsumer<ServerPlayer, Map<String, String>>> handlers = actionHandlers.get(screenType);
		if (handlers != null) {
			BiConsumer<ServerPlayer, Map<String, String>> handler = handlers.get(action.componentId());
			if (handler != null) {
				handler.accept(player, action.data());
				return;
			}
		}

		BiConsumer<ServerPlayer, Map<String, String>> fallback = fallbackHandlers.get(screenType);
		if (fallback != null) {
			Map<String, String> dataWithId = new HashMap<>(action.data());
			dataWithId.put(ScreenApi.FALLBACK_COMPONENT_ID_KEY, action.componentId());
			fallback.accept(player, dataWithId);
		} else {
			Pandorical.LOGGER.debug(
				"Unhandled screen action: screen='{}' component='{}' action='{}'",
				screenType, action.componentId(), action.action());
		}
	}
}
