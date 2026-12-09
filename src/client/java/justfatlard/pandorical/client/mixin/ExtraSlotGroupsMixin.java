package justfatlard.pandorical.client.mixin;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.ListIterator;
import java.util.Map;
import java.util.Set;
import justfatlard.pandorical.client.inventory.ExtraSlot;
import net.minecraft.client.gui.components.inventory.SlotGroup;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A screen groups its slots by section, and slot sections are a fixed set, so slots a mod adds to the inventory land
 * in the pack's group. The narrator reads a group as columns and rows only while its slots fill a grid, so the pack
 * would be read as "1 out of 29". Each mod's slots become a group of their own, named for it, after the screen's
 * own grouping.
 */
@Mixin(AbstractContainerScreen.class)
public abstract class ExtraSlotGroupsMixin extends Screen {
	@Shadow
	@Final
	private List<SlotGroup> slotGroups;

	@Shadow
	protected abstract int getTabOrderGroup(Slot.Section section);

	protected ExtraSlotGroupsMixin(Component title) {
		super(title);
	}

	@Inject(method = "setSlotWidgets", at = @At("TAIL"))
	private void pandorical$groupExtraSlots(List<SlotWidget> widgets, CallbackInfo ci) {
		Map<Component, List<SlotWidget>> extras = new LinkedHashMap<>();

		for (SlotWidget widget : widgets) {
			if (widget.slot() instanceof ExtraSlot extra)
				extras.computeIfAbsent(extra.group(), group -> new ArrayList<>()).add(widget);
		}

		if (extras.isEmpty()) return;

		Set<SlotWidget> moved = Collections.newSetFromMap(new IdentityHashMap<>());
		extras.values().forEach(moved::addAll);

		for (ListIterator<SlotGroup> groups = slotGroups.listIterator(); groups.hasNext(); ) {
			SlotGroup group = groups.next();

			if (group.children().stream().noneMatch(moved::contains)) continue;

			List<SlotWidget> kept = group.children().stream().filter(widget -> !moved.contains(widget)).toList();

			removeWidget(group);

			if (kept.isEmpty()) {
				groups.remove();
				continue;
			}

			SlotGroup rest = addWidget(new SlotGroup(group.getMessage(), new ArrayList<>(kept)));
			rest.setTabOrderGroup(group.getTabOrderGroup());
			groups.set(rest);
		}

		for (Map.Entry<Component, List<SlotWidget>> entry : extras.entrySet()) {
			SlotGroup own = addWidget(new SlotGroup(entry.getKey(), entry.getValue()));
			own.setTabOrderGroup(getTabOrderGroup(Slot.Section.INVENTORY));
			slotGroups.add(own);
		}
	}
}
