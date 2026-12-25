package justfatlard.pandorical.dialog;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

import justfatlard.pandorical.api.ComponentBuilder;
import justfatlard.pandorical.api.ComponentType;
import justfatlard.pandorical.api.DialogApi;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.ScreenBuilder;
import justfatlard.pandorical.protocol.ComponentDef;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * The one dialog screen: a speaker's name, what they say wrapped beneath it, an item and what it is
 * for, then the answers as buttons, four at a time with the rest scrolling. Laid out as village-quests'
 * conversations first were, which every conversation now shares.
 */
public final class Dialogs implements DialogApi {
	public static final Dialogs INSTANCE = new Dialogs();

	private Dialogs() {}

	public static final String SCREEN_TYPE = "pandorical_dialog";

	private static final int SCREEN_W = 300;
	private static final int SCREEN_H = 222;
	private static final int PADDING = 10;
	private static final int TITLE_Y = PADDING;
	private static final int TEXT_Y = 30;
	private static final int TEXT_WRAP = SCREEN_W - PADDING * 2;
	private static final int HINT_Y = 100;
	private static final String HINT_COLOR = "#FFAA00";
	private static final int BUTTONS_TOP = 120;
	private static final int BUTTON_H = 18;
	private static final int BUTTON_GAP = 4;
	private static final int BUTTON_W = SCREEN_W - PADDING * 2;
	private static final int BUTTON_STRIDE = BUTTON_H + BUTTON_GAP;
	private static final int VISIBLE_BUTTONS = 4;
	private static final int SCROLLBAR_ALLOWANCE = 8;
	/** Leading spaces clear a label off the icon drawn over its button's left end. */
	private static final String CLEAR_ICON = "     ";

	/** The dialog each player has open: its screen, how many answers it offered, and who is waiting on the answer. */
	private record Open(String screenId, int answers, Answer answer) {}

	private final Map<UUID, Open> open = new ConcurrentHashMap<>();
	private final AtomicBoolean registered = new AtomicBoolean();
	private long opened;

	@Override
	public void open(ServerPlayer player, Dialog dialog, Answer answer) {
		this.register();
		if (!PandoricalApi.isAvailable(player)) {
			inChat(player, dialog);
			answer.answered(player, WALKED_AWAY);
			return;
		}
		String screenId = SCREEN_TYPE + ":" + player.getUUID() + ":" + (++this.opened);
		// The new one is open before the old is told it was walked away from, so the old sees a conversation going on.
		Open before = this.open.put(player.getUUID(), new Open(screenId, dialog.answers(), answer));
		PandoricalApi.screens().open(player, build(screenId, dialog));
		if (before != null) before.answer().answered(player, WALKED_AWAY);
	}

	@Override
	public void close(ServerPlayer player) {
		Open was = this.open.remove(player.getUUID());
		if (was == null) return;
		PandoricalApi.screens().close(player, was.screenId());
		was.answer().answered(player, WALKED_AWAY);
	}

	@Override
	public boolean isOpen(ServerPlayer player) {
		return this.open.containsKey(player.getUUID());
	}

	private void register() {
		if (!this.registered.compareAndSet(false, true)) return;
		// Gone mid-conversation: walked away from, and not kept for a player object that is no more.
		// Not the networking DISCONNECT event, which can come on the network's thread: what is told here acts on the world.
		net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents.LEAVE.register(player -> {
			Open was = this.open.remove(player.getUUID());
			if (was != null) was.answer().answered(player, WALKED_AWAY);
		});
		PandoricalApi.screens().onClose(SCREEN_TYPE, player -> {
			Open was = this.open.get(player.getUUID());
			// Only its own screen's closing: a screen replaced by the next dialog closes too, and that one is still open.
			String showing = PandoricalApi.getOpenScreenId(player.getUUID());
			if (was == null || (showing != null && !showing.equals(was.screenId()))) return;
			this.open.remove(player.getUUID());
			was.answer().answered(player, WALKED_AWAY);
		});
		PandoricalApi.screens().onActionFallback(SCREEN_TYPE, (player, data) -> {
			String id = data.get("_componentId");
			if (id == null || !id.startsWith("answer:")) return;
			int index;
			try {
				index = Integer.parseInt(id.substring("answer:".length()));
			} catch (NumberFormatException e) {
				return;
			}
			player.level().getServer().execute(() -> {
				Open was = this.open.get(player.getUUID());
				// No button of its own, a client making one up: the dialog stays, waiting for a real answer.
				if (was == null || index < 0 || index >= was.answers()) return;
				this.open.remove(player.getUUID());
				// Closed before it is told: what it does with the answer may well open the next dialog.
				PandoricalApi.screens().close(player, was.screenId());
				was.answer().answered(player, index);
			});
		});
	}

	private static justfatlard.pandorical.protocol.OpenScreenS2C build(String screenId, Dialog dialog) {
		ScreenBuilder builder = new ScreenBuilder(SCREEN_TYPE)
			.id(screenId)
			.size(SCREEN_W, SCREEN_H)
			.title(dialog.title())
			.panel("bg", 0, 0, SCREEN_W, SCREEN_H, Map.of(
				ComponentType.PROP_BACKGROUND, "#CC1e1e1e",
				ComponentType.PROP_BORDER, "beveled"))
			.text("title", PADDING, TITLE_Y, Map.of(
				ComponentType.PROP_TEXT, dialog.title(),
				ComponentType.PROP_SHADOW, "true"))
			.text("text", PADDING, TEXT_Y, Map.of(
				ComponentType.PROP_TEXT, dialog.text(),
				ComponentType.PROP_WRAP_WIDTH, String.valueOf(TEXT_WRAP)));
		if (dialog.hint() != null) {
			builder.itemIcon("hint_icon", PADDING, HINT_Y, dialog.hint().itemId(), dialog.hint().count())
				.text("hint_label", PADDING + 20, HINT_Y + 4, Map.of(
					ComponentType.PROP_TEXT, dialog.hint().label(),
					"color", HINT_COLOR,
					ComponentType.PROP_SHADOW, "true"));
		}

		int first = 0;
		int scrollTop = BUTTONS_TOP;
		if (dialog.pinned() != null) {
			Choice pinned = dialog.pinned();
			Icon icon = dialog.pinnedIcon() != null ? dialog.pinnedIcon() : pinned.icon() != null ? new Icon(pinned.icon(), 1) : null;
			var button = new ComponentBuilder("answer:0", ComponentType.BUTTON)
				.bounds(PADDING, BUTTONS_TOP, BUTTON_W, BUTTON_H)
				.prop(ComponentType.PROP_LABEL, icon != null ? CLEAR_ICON + pinned.label() : pinned.label());
			if (pinned.accent() != null) button.prop(ComponentType.PROP_ACCENT, pinned.accent());
			builder.component(button.build());
			if (icon != null) builder.itemIcon("answer:0:icon", PADDING + 3, BUTTONS_TOP + 1, icon.itemId(), icon.count());
			first = 1;
			scrollTop += BUTTON_STRIDE;
		}

		List<Choice> choices = dialog.choices();
		boolean scrolls = choices.size() > VISIBLE_BUTTONS;
		int visible = Math.min(choices.size(), VISIBLE_BUTTONS);
		int panelHeight = Math.max(1, visible * BUTTON_STRIDE - BUTTON_GAP);
		int width = scrolls ? BUTTON_W - SCROLLBAR_ALLOWANCE : BUTTON_W;
		List<ComponentDef> buttons = new ArrayList<>();
		for (int i = 0; i < choices.size(); i++) {
			Choice choice = choices.get(i);
			String id = "answer:" + (i + first);
			var button = new ComponentBuilder(id, ComponentType.BUTTON)
				.bounds(0, i * BUTTON_STRIDE, width, BUTTON_H)
				.prop(ComponentType.PROP_LABEL, choice.icon() != null ? CLEAR_ICON + choice.label() : choice.label());
			if (choice.accent() != null) button.prop(ComponentType.PROP_ACCENT, choice.accent());
			buttons.add(button.build());
			if (choice.icon() != null) {
				// Drawn over the button with no click of its own: a press falls through to the button.
				buttons.add(new ComponentBuilder(id + ":icon", ComponentType.ITEM_ICON)
					.bounds(3, i * BUTTON_STRIDE + 1, 16, 16)
					.prop(ComponentType.PROP_ITEM_ID, choice.icon())
					.prop(ComponentType.PROP_ITEM_COUNT, "1")
					.build());
			}
		}
		builder.scrollPanel("answers", PADDING, scrollTop, BUTTON_W, panelHeight, Map.of(
			"item_height", String.valueOf(BUTTON_STRIDE),
			"visible_items", String.valueOf(VISIBLE_BUTTONS),
			"total_items", String.valueOf(choices.size())), buttons);
		return builder.build();
	}

	/** For a player without the screen: the text, and the answers it would have offered. */
	private static void inChat(ServerPlayer player, Dialog dialog) {
		player.sendSystemMessage(Component.literal(dialog.title() + ": ").withStyle(ChatFormatting.GOLD)
			.append(Component.literal(dialog.text()).withStyle(ChatFormatting.WHITE)));
		List<String> answers = new ArrayList<>();
		if (dialog.pinned() != null) answers.add(dialog.pinned().label());
		dialog.choices().forEach(choice -> answers.add(choice.label()));
		if (!answers.isEmpty()) player.sendSystemMessage(Component.literal("  " + String.join(" · ", answers)).withStyle(ChatFormatting.GRAY));
	}
}
