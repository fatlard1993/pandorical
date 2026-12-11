package justfatlard.pandorical.mixin;

import java.util.Optional;
import justfatlard.pandorical.npc.Npcs;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.storage.ValueInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Loads an NPC npcd saved before its NPCs were Pandorical's as one of Pandorical's: the game knows
 * no {@code npcd-justfatlard:npc} any more, and would otherwise drop it from the world unread.
 */
@Mixin(EntityType.class)
public abstract class LegacyNpcTypeMixin {
	@Inject(method = "by(Lnet/minecraft/world/level/storage/ValueInput;)Ljava/util/Optional;", at = @At("RETURN"), cancellable = true)
	private static void pandorical$readLegacyNpc(ValueInput input, CallbackInfoReturnable<Optional<EntityType<?>>> cir) {
		if (cir.getReturnValue().isEmpty() && Npcs.LEGACY_ID.toString().equals(input.getStringOr("id", ""))) {
			cir.setReturnValue(Optional.of(Npcs.NPC));
		}
	}
}
