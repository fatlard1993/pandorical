package justfatlard.pandorical.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import justfatlard.pandorical.screen.PandoricalMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.ContainerOpenersCounter;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Every few ticks a chest or barrel counts again who has it open, by the game's own chest menu alone.
 * Somebody with it open on one of our screens counts too, or its lid would fall with them still in it.
 */
@Mixin(ContainerOpenersCounter.class)
public abstract class LidOpenersMixin {
	@Shadow private int openCount;

	@ModifyReturnValue(method = "hasContainerOpen", at = @At("RETURN"))
	private boolean pandorical$onOurScreen(boolean open, Entity entity, BlockPos pos) {
		return open || entity instanceof Player player && !player.isSpectator()
			&& player.containerMenu instanceof PandoricalMenu menu && menu.shows(player.level(), pos);
	}

	/** Our screens stay up out of reach, where the count has dropped them already: counted out twice, the next opening would lift no lid. */
	@Inject(method = "decrementOpeners", at = @At("HEAD"), cancellable = true)
	private void pandorical$notBelowNobody(LivingEntity closer, Level level, BlockPos pos, BlockState state, CallbackInfo ci) {
		if (openCount <= 0) ci.cancel();
	}
}
