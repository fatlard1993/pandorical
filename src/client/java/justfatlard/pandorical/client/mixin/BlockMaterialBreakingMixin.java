package justfatlard.pandorical.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import justfatlard.pandorical.client.renderer.ClientBlockMaterials;
import justfatlard.pandorical.client.renderer.ClientBlockShapes;
import justfatlard.pandorical.client.renderer.Crumbs;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.TerrainParticle;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A position the server gave a material is mined and broken as that material: the hit sound and
 * the cracks flying off the face while it is mined, and the crumbs as it goes. The block's own
 * state still says where it is solid, so the crumbs come off the shape it has there, no more of
 * them than a full block throws ({@link Crumbs}).
 */
@Mixin(ClientLevel.class)
public abstract class BlockMaterialBreakingMixin {
	/** Mining it, the hits and cracks: what the server's mining events and the first hit both play. */
	@WrapOperation(method = "addBreakingBlockEffects", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/multiplayer/ClientLevel;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"))
	private BlockState pandorical$breakingMaterial(ClientLevel level, BlockPos pos, Operation<BlockState> original) {
		return ClientBlockMaterials.as(original.call(level, pos), pos);
	}

	/** Broken, the crumbs: given the state it was, with the position, by the break's level event. */
	@Inject(method = "addDestroyBlockEffect", at = @At("HEAD"), cancellable = true)
	private void pandorical$destroyMaterial(BlockPos pos, BlockState state, CallbackInfo ci) {
		BlockState material = ClientBlockMaterials.as(state, pos);
		if (material == state) return;
		ci.cancel();
		((ClientLevel) (Object) this).addDestroyBlockEffect(pos, material);
	}

	@WrapOperation(method = "addDestroyBlockEffect", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/phys/shapes/VoxelShape;forAllBoxes(Lnet/minecraft/world/phys/shapes/Shapes$DoubleLineConsumer;)V"))
	private void pandorical$noMoreCrumbsThanABlock(VoxelShape shape, Shapes.DoubleLineConsumer everyBox, Operation<Void> original,
			@Local(argsOnly = true) BlockPos pos, @Local(argsOnly = true) BlockState state) {
		if (!ClientBlockShapes.any || ClientBlockShapes.at(pos) == null || !Crumbs.tooMany(shape)) {
			original.call(shape, everyBox);
			return;
		}
		ClientLevel level = (ClientLevel) (Object) this;
		for (Vec3 at : Crumbs.in(shape, level.getRandom())) {
			Minecraft.getInstance().particleEngine.add(new TerrainParticle(level, pos.getX() + at.x, pos.getY() + at.y, pos.getZ() + at.z,
				at.x - 0.5, at.y - 0.5, at.z - 0.5, state, pos));
		}
	}
}
