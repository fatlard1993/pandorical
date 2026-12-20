package justfatlard.pandorical.client.actions;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;


/** One action menu: its name, the key that opens it, and its buttons laid out as they will be. */
final class MenuEditScreen extends Screen {
	private static final int GAP = 4;

	private final Screen parent;
	private final ActionMenus.Menu menu;
	private boolean awaitingKey;
	private Button keyButton;

	MenuEditScreen(Screen parent, ActionMenus.Menu menu) {
		super(Component.literal("Action menu"));
		this.parent = parent;
		this.menu = menu;
	}

	@Override
	protected void init() {
		int left = width / 2 - 150;
		EditBox name = new EditBox(font, left, 36, 146, 20, Component.literal("Name"));
		name.setMaxLength(40);
		name.setValue(menu.name);
		name.setResponder(v -> menu.name = v.isBlank() ? "Actions" : v);
		// The server's menus are named by the server, and renaming one would last until the next
		// join and no longer.
		name.setEditable(!menu.builtin);
		addRenderableWidget(name);

		keyButton = addRenderableWidget(Button.builder(keyLabel(), b -> {
			awaitingKey = true;
			b.setMessage(Component.literal("> press a key or mouse button, Escape for none <"));
		}).bounds(left + 154, 36, 146, 20).build());

		// The buttons, in the grid the menu will open in, and one more square to add another -
		// except on the server's own, where there is nothing to add and nothing to edit.
		int count = menu.builtin ? menu.buttons.size() : menu.buttons.size() + 1;
		int cols = ActionMenuScreen.columns(count);
		int step = IconButton.SIZE + GAP;
		int gridLeft = (width - (cols * step - GAP)) / 2;
		for (int i = 0; i < count; i++) {
			int x = gridLeft + (i % cols) * step;
			int y = 76 + (i / cols) * step;
			if (i < menu.buttons.size()) {
				ActionMenus.Entry entry = menu.buttons.get(i);
				int index = i;
				String shown = entry.label.isEmpty() ? "(no label)" : entry.label;
				IconButton icon = addRenderableWidget(new IconButton(x, y, IconButton.iconOf(entry.icon),
					Component.literal(shown), ActionMenus.MENU.equals(entry.type),
					b -> minecraft.gui.setScreen(new ButtonEditScreen(this, menu, index))));
				if (menu.builtin) icon.active = false;
			} else {
				addRenderableWidget(new IconButton(x, y, new ItemStack(Items.WRITABLE_BOOK), Component.literal("Add a button"),
					b -> minecraft.gui.setScreen(new ButtonEditScreen(this, menu, -1))));
			}
		}

		// Beside adding one by hand: the ones the mods here have already named and chosen an icon
		// for. Hidden when this server promotes nothing, rather than opening on an empty list.
		if (!menu.builtin && !ActionMenus.promoted().isEmpty()) {
			addRenderableWidget(Button.builder(Component.literal("Add what this server offers..."),
				b -> minecraft.gui.setScreen(new PromotedPickerScreen(this, added -> {
					menu.buttons.add(added);
					ActionMenus.save();
				}))).bounds(width / 2 - 110, height - 56, 220, 20).build());
		}

		addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose())
			.bounds(width / 2 - 75, height - 30, 150, 20).build());
	}

	private Component keyLabel() {
		return Component.literal("Opens with: ").append(MenuListScreen.keyName(menu.key));
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (awaitingKey) {
			choose(event.key() == InputConstants.KEY_ESCAPE ? "" : InputConstants.getKey(event).getName());
			return true;
		}
		return super.keyPressed(event);
	}

	/** A mouse button chosen as a key does. Not the left one, which is how the screen is used. */
	@Override
	public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent click, boolean doubleClick) {
		if (awaitingKey && click.button() != InputConstants.MOUSE_BUTTON_LEFT) {
			choose(InputConstants.Type.MOUSE.getOrCreate(click.button()).getName());
			return true;
		}
		return super.mouseClicked(click, doubleClick);
	}

	private void choose(String chosen) {
		awaitingKey = false;
		// Taken by another menu, the first one wins and this one never opens, with the editor
		// still reading "Opens with" over a key that does nothing. Refused instead, and said.
		ActionMenus.Menu taken = chosen.isEmpty() ? null : ActionMenus.usingKey(chosen, menu);
		if (taken != null) {
			clash = Component.literal("\"" + taken.name + "\" already opens with "
				+ MenuListScreen.keyName(chosen).getString());
			return;
		}
		clash = null;
		menu.key = chosen;
		// A built-in is rebuilt every join, so its key is kept apart from the menu itself.
		if (menu.builtin) ActionMenus.rememberBuiltinKey(menu); else ActionMenus.save();
		keyButton.setMessage(keyLabel());
	}

	/** Why the last key was refused, shown under the button until another is chosen. */
	private Component clash;

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics) {
		int mouseX = graphics.mouseX();
		int mouseY = graphics.mouseY();
		float partialTick = graphics.partialTicks();
		super.extractRenderState(graphics);
		graphics.centeredText(font, title, width / 2, 16, 0xFFFFFFFF);
		graphics.centeredText(font, Component.literal("Click a button to change it; the book adds one."),
			width / 2, 64, 0xFFA0A0A0);
		if (clash != null) graphics.centeredText(font, clash, width / 2, 76, 0xFFFF7070);
	}

	@Override
	public void onClose() {
		ActionMenus.save();
		minecraft.gui.setScreen(parent);
	}
}
