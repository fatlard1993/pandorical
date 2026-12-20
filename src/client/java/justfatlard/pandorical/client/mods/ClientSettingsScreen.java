package justfatlard.pandorical.client.mods;

import com.google.gson.Gson;
import justfatlard.pandorical.client.settings.ClientSettings;
import justfatlard.pandorical.settings.Colors;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * One client mod's settings, drawn by the client: from the mods list on the title screen, or on a
 * server without Pandorical, where nothing else would show them. On a Pandorical server the same
 * settings are on the server's mods screen instead.
 *
 * <p>Every kind the server's page has, reading and writing the same encoded values through
 * {@link ClientSettings.SettingImpl}, so a mod declares its settings once and both pages agree.
 */
@Environment(EnvType.CLIENT)
public final class ClientSettingsScreen extends Screen {
	private static final int TOP = 32;
	private static final int ROW = 24;
	private static final int LINE = 10;
	private static final int CONTROL_W = 120;
	private static final int RESET_W = 20;
	private static final int WHITE = 0xFFFFFFFF;
	private static final int GREY = 0xFFA0A0A0;
	private static final int RED = 0xFFFF6060;
	private static final Gson GSON = new Gson();

	private record Label(String text, int x, int y, int color) {}

	private record Swatch(int x, int y, int argb) {}

	private final Screen parent;
	private final ClientSettings.GroupImpl group;
	private final List<Label> labels = new ArrayList<>();
	private final List<Swatch> swatches = new ArrayList<>();
	/** Sections folded against how they start, by key. */
	private final Set<String> flipped = new HashSet<>();
	/** Why the last value typed into a setting was refused, by key. */
	private final Map<String, String> refusals = new HashMap<>();
	/** What is typed into each field and not yet taken, so a rebuild keeps it; by field id. */
	private final Map<String, String> typing = new HashMap<>();
	private @Nullable String focusedField;
	private int scroll;
	private int contentHeight;

	public ClientSettingsScreen(Screen parent, ClientSettings.GroupImpl group) {
		super(Component.literal(group.modName));
		this.parent = parent;
		this.group = group;
	}

	private int left() { return Math.max(8, width / 2 - 170); }
	private int right() { return Math.min(width - 8, width / 2 + 170); }
	private int bottom() { return height - 32; }

	/** Vanilla tabs on from the focused field after a rebuild when the last input was a key, so a field that rebuilds as it is typed in would lose the caret after one character. */
	@Override
	protected void setInitialFocus() {
		if (getFocused() == null) super.setInitialFocus();
	}

	@Override
	protected void init() {
		labels.clear();
		swatches.clear();
		int y = TOP - scroll;
		boolean folded = false;
		for (ClientSettings.SettingImpl item : group.items()) {
			if (item.kind.equals("section")) {
				folded = Boolean.parseBoolean(item.attrs.getOrDefault("collapsed", "false")) != flipped.contains(item.key);
				y = section(item, folded, y);
				continue;
			}
			if (folded) continue;
			if (item.kind.equals("note")) {
				y = wrap(item.label, left(), y, right() - left(), GREY) + 4;
				continue;
			}
			y = item.kind.equals("strings") ? strings(item, y) : setting(item, y);
		}
		contentHeight = y + scroll - TOP;
		addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose())
			.bounds(width / 2 - 50, height - 26, 100, 20).build());
	}

	private int section(ClientSettings.SettingImpl item, boolean folded, int y) {
		place(Button.builder(Component.literal(folded ? "▸" : "▾"), b -> {
			if (!flipped.remove(item.key)) flipped.add(item.key);
			rebuild();
		}).bounds(left(), y + 2, 14, 14).build(), y + 2, 14);
		labels.add(new Label(item.label, left() + 18, y + 5, WHITE));
		y += 20;
		if (!folded && !item.description.isEmpty()) y = wrap(item.description, left() + 8, y, right() - left() - 8, GREY);
		return y + 2;
	}

	/** A label on the left, what it says under it, and the control on the right. */
	private int setting(ClientSettings.SettingImpl item, int y) {
		int controlX = right() - CONTROL_W;
		int labelW = controlX - RESET_W - 6 - left();
		int textY = y + 6;
		int after = wrap(item.label, left(), textY, labelW, WHITE);
		if (!item.description.isEmpty()) after = wrap(item.description, left(), after, labelW, GREY);
		if (item.restart()) after = wrap("Needs a restart: takes effect when you restart your game.", left(), after, labelW, GREY);
		String refused = refusals.get(item.key);
		if (refused != null) after = wrap(refused, left(), after, labelW, RED);

		List<AbstractWidget> controls = controls(item, controlX, y);
		for (AbstractWidget control : controls) {
			control.active = item.enabled();
			if (control instanceof EditBox box) box.setEditable(item.enabled());
			place(control, y, 20);
		}
		String fallback = item.defaultValue();
		if (fallback != null && !Objects.equals(fallback, item.value()) && item.enabled()) {
			Button reset = Button.builder(Component.literal("↺"), b -> {
				refusals.remove(item.key);
				item.offer(fallback);
				forgetTyping(item.key);
				rebuild();
			}).bounds(controlX - RESET_W - 4, y, RESET_W, 20).build();
			reset.setTooltip(Tooltip.create(Component.literal("Back to the default")));
			place(reset, y, 20);
		}
		return Math.max(y + ROW, after + 4);
	}

	private List<AbstractWidget> controls(ClientSettings.SettingImpl item, int x, int y) {
		return switch (item.kind) {
			case "toggle" -> List.of(Button.builder(Component.translatable(Boolean.parseBoolean(item.value()) ? "options.on" : "options.off"),
				b -> change(item, String.valueOf(!Boolean.parseBoolean(item.value())))).bounds(x, y, CONTROL_W, 20).build());
			case "choice" -> {
				List<String> ids = new ArrayList<>(item.options.keySet());
				String shown = item.options.getOrDefault(item.value(), item.value());
				yield List.of(new ChoiceButton(x, y, CONTROL_W, Component.literal(shown),
					step -> change(item, ids.get(Math.floorMod(ids.indexOf(item.value()) + step, ids.size())))));
			}
			case "number", "decimal" -> {
				EditBox box = field(item, item.key, x + 22, y, CONTROL_W - 44, item.value());
				yield List.of(
					Button.builder(Component.literal("-"), b -> change(item, stepped(item, -1))).bounds(x, y, 20, 20).build(),
					box,
					Button.builder(Component.literal("+"), b -> change(item, stepped(item, 1))).bounds(x + CONTROL_W - 20, y, 20, 20).build());
			}
			case "color" -> {
				boolean alpha = Boolean.parseBoolean(item.attrs.getOrDefault("alpha", "false"));
				Integer argb = Colors.parse(item.value(), true);
				if (argb != null) swatches.add(new Swatch(x, y + 1, argb));
				String hex = argb == null ? item.value() : Colors.format(argb, alpha);
				yield List.of(field(item, item.key, x + 22, y, CONTROL_W - 22, hex));
			}
			case "text" -> List.of(field(item, item.key, x, y, CONTROL_W, item.value()));
			default -> List.of();
		};
	}

	/** The value one step along, for a number's buttons. */
	private static String stepped(ClientSettings.SettingImpl item, int direction) {
		if (item.kind.equals("number")) {
			try {
				return String.valueOf(Math.clamp(Integer.parseInt(item.value()) + (long) direction * item.step, item.min, item.max));
			} catch (NumberFormatException e) {
				return item.value();
			}
		}
		double step = Double.parseDouble(item.attrs.getOrDefault("step", "0.1"));
		double min = Double.parseDouble(item.attrs.getOrDefault("min", "0"));
		double max = Double.parseDouble(item.attrs.getOrDefault("max", "1"));
		int places = Math.max(0, java.math.BigDecimal.valueOf(step).stripTrailingZeros().scale());
		double next = Math.clamp(Double.parseDouble(item.value()) + direction * step, min, max);
		return String.format(Locale.ROOT, "%." + places + "f", next);
	}

	/** A list's entries, each editable with a button that removes it, and a field to add one. */
	private int strings(ClientSettings.SettingImpl item, int y) {
		int width = right() - left();
		y = wrap(item.label, left(), y + 2, width, WHITE);
		if (!item.description.isEmpty()) y = wrap(item.description, left(), y, width, GREY);
		if (item.restart()) y = wrap("Needs a restart: takes effect when you restart your game.", left(), y, width, GREY);
		String refused = refusals.get(item.key);
		if (refused != null) y = wrap(refused, left(), y, width, RED);
		y += 3;
		List<String> entries = entries(item);
		for (int i = 0; i < entries.size(); i++) {
			int index = i;
			String entryId = "entry:" + item.key + ":" + i;
			EditBox box = new EditBox(font, left() + 8, y + 2, width - 8 - 60, 16, Component.literal(item.label));
			box.setMaxLength(Integer.parseInt(item.attrs.getOrDefault("maxLength", "256")));
			box.setValue(typing.getOrDefault(entryId, entries.get(i)));
			box.setResponder(text -> {
				List<String> edited = new ArrayList<>(entries(item));
				if (index >= edited.size()) return;
				edited.set(index, text.strip());
				typed(item, text.isBlank() ? "An entry cannot be empty; Remove takes it off" : null, GSON.toJson(edited), entryId, text);
			});
			if (entryId.equals(focusedField)) setInitialFocus(box);
			box.active = item.enabled();
			box.setEditable(item.enabled());
			place(box, y + 2, 16);
			Button remove = Button.builder(Component.translatable("pandorical.settings.remove"), b -> {
				List<String> shrunk = new ArrayList<>(entries(item));
				if (index < shrunk.size()) shrunk.remove(index);
				change(item, GSON.toJson(shrunk));
				forgetTyping(item.key);
			}).bounds(right() - 56, y, 56, 20).build();
			remove.active = item.enabled();
			place(remove, y, 20);
			y += 22;
		}
		String addId = "add:" + item.key;
		EditBox adding = new EditBox(font, left() + 8, y + 2, width - 8 - 44 - RESET_W - 6, 16, Component.literal("New entry"));
		adding.setHint(Component.literal("New entry"));
		adding.setMaxLength(Integer.parseInt(item.attrs.getOrDefault("maxLength", "256")));
		adding.setValue(typing.getOrDefault(addId, ""));
		adding.setResponder(text -> {
			typing.put(addId, text);
			focusedField = addId;
		});
		adding.active = item.enabled();
		adding.setEditable(item.enabled());
		if (addId.equals(focusedField)) setInitialFocus(adding);
		place(adding, y + 2, 16);
		Button add = Button.builder(Component.literal("Add"), b -> {
			String draft = typing.getOrDefault(addId, "").strip();
			if (draft.isEmpty()) return;
			List<String> grown = new ArrayList<>(entries(item));
			grown.add(draft);
			typing.remove(addId);
			change(item, GSON.toJson(grown));
		}).bounds(right() - 44, y, 44, 20).build();
		add.active = item.enabled();
		place(add, y, 20);
		String fallback = item.defaultValue();
		if (fallback != null && !Objects.equals(entries(fallback), entries(item)) && item.enabled()) {
			Button reset = Button.builder(Component.literal("↺"), b -> {
				refusals.remove(item.key);
				item.offer(fallback);
				forgetTyping(item.key);
				rebuild();
			}).bounds(right() - 44 - RESET_W - 4, y, RESET_W, 20).build();
			reset.setTooltip(Tooltip.create(Component.literal("Back to the default")));
			place(reset, y, 20);
		}
		return y + 26;
	}

	private static List<String> entries(ClientSettings.SettingImpl item) {
		return entries(item.value());
	}

	private static List<String> entries(String json) {
		try {
			String[] read = GSON.fromJson(json, String[].class);
			return read == null ? List.of() : List.of(read);
		} catch (RuntimeException e) {
			return List.of();
		}
	}

	/** A field whose text is offered as it is typed, kept across a rebuild with its focus. */
	private EditBox field(ClientSettings.SettingImpl item, String id, int x, int y, int w, String value) {
		EditBox box = new EditBox(font, x, y + 2, w, 16, Component.literal(item.label));
		box.setMaxLength(Integer.parseInt(item.attrs.getOrDefault("maxLength", "256")));
		box.setValue(typing.getOrDefault(id, value));
		box.setResponder(text -> typed(item, null, text, id, text));
		if (id.equals(focusedField)) setInitialFocus(box);
		return box;
	}

	/**
	 * Typed text offered to the setting: taken when it will do, and otherwise left with the reason
	 * under the setting. The page is rebuilt only when that reason appears, changes or goes.
	 */
	private void typed(ClientSettings.SettingImpl item, @Nullable String refusedAlready, String encoded, String fieldId, String text) {
		typing.put(fieldId, text);
		focusedField = fieldId;
		String why = refusedAlready != null ? refusedAlready : item.offer(encoded);
		String was = why == null ? refusals.remove(item.key) : refusals.put(item.key, why);
		if (!Objects.equals(was, why) || item.kind.equals("color")) rebuild();
	}

	/** A button's change: refused ones are said under the setting like typed ones. */
	private void change(ClientSettings.SettingImpl item, String encoded) {
		String why = item.offer(encoded);
		if (why == null) refusals.remove(item.key);
		else refusals.put(item.key, why);
		forgetTyping(item.key);
		rebuild();
	}

	private void forgetTyping(String key) {
		typing.keySet().removeIf(id -> id.equals(key) || id.startsWith("entry:" + key + ":"));
		if (focusedField != null && (focusedField.equals(key) || focusedField.startsWith("entry:" + key + ":"))) focusedField = null;
	}

	private void rebuild() {
		rebuildWidgets();
	}

	/** Added only where it would be seen, so a long page scrolls without drawing over the footer. */
	private void place(AbstractWidget widget, int y, int height) {
		if (y >= TOP - 2 && y + height <= bottom()) addRenderableWidget(widget);
	}

	private int wrap(String text, int x, int y, int width, int color) {
		for (var line : font.split(Component.literal(text), Math.max(20, width))) {
			StringBuilder plain = new StringBuilder();
			line.accept((index, style, codePoint) -> {
				plain.appendCodePoint(codePoint);
				return true;
			});
			labels.add(new Label(plain.toString(), x, y, color));
			y += LINE;
		}
		return y;
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
		int most = Math.max(0, contentHeight - (bottom() - TOP));
		scroll = Math.clamp(scroll - (int) Math.signum(vertical) * ROW, 0, most);
		rebuild();
		return true;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics) {
		int mouseX = graphics.mouseX();
		int mouseY = graphics.mouseY();
		float partialTick = graphics.partialTicks();
		super.extractRenderState(graphics);
		graphics.centeredText(font, title, width / 2, 12, WHITE);
		graphics.enableScissor(0, TOP - 2, width, bottom());
		for (Label label : labels) graphics.text(font, label.text(), label.x(), label.y(), label.color());
		for (Swatch swatch : swatches) {
			graphics.fill(swatch.x() - 1, swatch.y() - 1, swatch.x() + 19, swatch.y() + 19, 0xFF000000);
			graphics.fill(swatch.x(), swatch.y(), swatch.x() + 18, swatch.y() + 18, swatch.argb());
		}
		graphics.disableScissor();
	}

	@Override
	public void onClose() {
		minecraft.gui.setScreen(parent);
	}

	/**
	 * A choice that steps both ways from any hands: a click or Enter forward, Shift with either
	 * backward, a right-click backward (a pad's second button), and the left and right arrows while
	 * it has focus.
	 */
	private static final class ChoiceButton extends Button.Plain {
		private final java.util.function.IntConsumer step;

		ChoiceButton(int x, int y, int width, Component shown, java.util.function.IntConsumer step) {
			super(x, y, width, 20, shown, button -> {}, DEFAULT_NARRATION);
			this.step = step;
		}

		@Override
		public void onPress(net.minecraft.client.input.InputWithModifiers input) {
			step.accept(input.hasShiftDown() || com.mojang.blaze3d.platform.InputConstants.isKeyDown(com.mojang.blaze3d.platform.InputConstants.KEY_LSHIFT) ? -1 : 1);
		}

		@Override
		protected boolean isValidClickButton(net.minecraft.client.input.MouseButtonInfo info) {
			return info.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT
				|| info.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT;
		}

		@Override
		public void onClick(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
			if (event.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT) step.accept(-1);
			else onPress(event);
		}

		@Override
		public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
			if (!isActive() || !isFocused()) return false;
			if (event.key() == com.mojang.blaze3d.platform.InputConstants.KEY_LEFT) {
				playDownSound(net.minecraft.client.Minecraft.getInstance().getSoundManager());
				step.accept(-1);
				return true;
			}
			if (event.key() == com.mojang.blaze3d.platform.InputConstants.KEY_RIGHT) {
				playDownSound(net.minecraft.client.Minecraft.getInstance().getSoundManager());
				step.accept(1);
				return true;
			}
			return super.keyPressed(event);
		}
	}
}
