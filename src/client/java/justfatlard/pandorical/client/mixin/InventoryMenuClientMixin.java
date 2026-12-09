package justfatlard.pandorical.client.mixin;

import justfatlard.pandorical.client.inventory.ClientInventorySlotRegistry;
import justfatlard.pandorical.client.inventory.ExtraSlot;
import justfatlard.pandorical.protocol.PlayerInventoryRegistrationsS2C;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.InventoryMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Mirrors the slots the server-side {@code InventoryMenuMixin} adds; vanilla slot sync fills the
 * placeholder containers. {@link LocalPlayer} only: the integrated server runs this constructor
 * for its {@code ServerPlayer} too.
 */
@Environment(EnvType.CLIENT)
@Mixin(InventoryMenu.class)
public abstract class InventoryMenuClientMixin extends AbstractContainerMenu {

    protected InventoryMenuClientMixin() {
        super(null, 0);
    }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void pandorical$addClientExtraSlots(Inventory playerInventory, boolean active, Player player,
                                                CallbackInfo ci) {
        if (!(player instanceof LocalPlayer)) return;

        for (PlayerInventoryRegistrationsS2C.SlotGroup group : ClientInventorySlotRegistry.getGroups()) {
            int size = group.slots().size();
            if (size == 0) continue;

            SimpleContainer dummyContainer = new SimpleContainer(size);
            Component name = groupName(group.namespace());

            for (PlayerInventoryRegistrationsS2C.SlotPosition pos : group.slots()) {
                this.addSlot(new ExtraSlot(dummyContainer, pos.slotIndex(), pos.screenX(), pos.screenY(), name));
            }
        }
    }

    /** What the narrator calls a mod's slots: its own words for them if it has some, else the mod's name. */
    private static Component groupName(String namespace) {
        String mod = namespace.contains(":") ? namespace.substring(0, namespace.indexOf(':')) : namespace;
        String fallback = FabricLoader.getInstance().getModContainer(mod)
            .map(container -> container.getMetadata().getName())
            .orElse(mod);

        return Component.translatableWithFallback("pandorical.slot_group." + namespace.replace(':', '.'), fallback);
    }
}
