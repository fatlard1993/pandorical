package justfatlard.pandorical.mixin;

import justfatlard.pandorical.program.Horns;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.InstrumentItem;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A horn that sounds is heard by programs. After the sound and before its wear, which may break the horn; one on cooldown is never used. */
@Mixin(InstrumentItem.class)
public abstract class InstrumentItemMixin {
	@Inject(method = "use", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
		target = "Lnet/minecraft/world/item/InstrumentItem;play(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/item/Instrument;)V"))
	private void pandorical$heard(Level level, Player player, InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
		if (player instanceof ServerPlayer blower) Horns.blown(blower, player.getItemInHand(hand));
	}
}
