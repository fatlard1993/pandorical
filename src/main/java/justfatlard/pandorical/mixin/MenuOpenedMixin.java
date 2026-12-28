package justfatlard.pandorical.mixin;

import justfatlard.pandorical.menu.MenuButtons;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.OptionalInt;

/** Once the open packet has gone out, so a client hears of a menu's buttons with the menu already there. */
@Mixin(ServerPlayer.class)
public abstract class MenuOpenedMixin {
    @Inject(method = "openMenu", at = @At("RETURN"))
    private void pandorical$menuOpened(MenuProvider provider, CallbackInfoReturnable<OptionalInt> cir) {
        if (cir.getReturnValue().isEmpty()) return;
        ServerPlayer self = (ServerPlayer) (Object) this;
        MenuButtons.INSTANCE.opened(self, self.containerMenu);
    }
}
