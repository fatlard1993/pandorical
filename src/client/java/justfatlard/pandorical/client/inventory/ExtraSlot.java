package justfatlard.pandorical.client.inventory;

import net.minecraft.network.chat.Component;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.Slot;

/** A slot a mod added to the player's inventory through Pandorical, and the name its group is read out by. */
public final class ExtraSlot extends Slot {
	private final Component group;

	public ExtraSlot(Container container, int slot, int x, int y, Component group) {
		super(container, slot, x, y, Slot.Section.INVENTORY);
		this.group = group;
	}

	public Component group() {
		return group;
	}
}
