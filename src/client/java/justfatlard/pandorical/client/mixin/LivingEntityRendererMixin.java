package justfatlard.pandorical.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import justfatlard.pandorical.client.animation.EntityAnimations;
import justfatlard.pandorical.client.entitymodel.ClientEntityModels;
import justfatlard.pandorical.client.renderer.AnimationHolder;
import justfatlard.pandorical.client.renderer.EntityOverlayLayer;
import justfatlard.pandorical.client.renderer.EntityOverlayStore;
import justfatlard.pandorical.client.renderer.OverlayTextureHolder;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin<T extends LivingEntity, S extends LivingEntityRenderState, M extends EntityModel<? super S>> {

	@Shadow
	protected M model;

	/** The renderer's own model, while an assigned one stands in for it during one entity's submit. */
	@Unique
	private M pandorical$ownModel;

	@Shadow
	protected abstract boolean addLayer(RenderLayer<S, M> layer);

	@Inject(method = "<init>", at = @At("TAIL"))
	@SuppressWarnings("unchecked")
	private void pandorical$addOverlayLayer(EntityRendererProvider.Context context, M model,
			float shadowRadius, CallbackInfo ci) {
		this.addLayer(new EntityOverlayLayer<>((RenderLayerParent<S, M>) this));
		this.addLayer(new justfatlard.pandorical.client.renderer.HeadRingLayer<>((RenderLayerParent<S, M>) this));
	}

	@Inject(
		method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V",
		at = @At("TAIL")
	)
	private void pandorical$extractOverlay(T entity, S state, float partialTick, CallbackInfo ci) {
		// All written every time, null included: render states are pooled and reused.
		((OverlayTextureHolder) state).pandorical$setOverlayTexture(
			EntityOverlayStore.get(entity.getId()));
		((justfatlard.pandorical.client.renderer.HeadRingHolder) state).pandorical$setHeadRing(
			justfatlard.pandorical.client.renderer.HeadRingStore.get(entity.getId()));

		EntityAnimations.Active animation = EntityAnimations.playing(entity.getId());
		AnimationHolder holder = (AnimationHolder) state;
		holder.pandorical$setAnimation(animation);
		// One reading of the clock for the whole entity: every model posed from this state has to
		// land on the same instant, or two of them drift apart by however long the frame took.
		holder.pandorical$setAnimationElapsed(
			animation == null ? 0L : System.currentTimeMillis() - animation.startedAt());

		ClientEntityModels.extract((LivingEntityRenderer<?, ?, ?>) (Object) this, entity, state);
		justfatlard.pandorical.client.body.Ragdolls.atRest(entity, state);

		var vehicle = entity.getVehicle();
		org.joml.Quaternionfc turned = vehicle == null ? null : justfatlard.pandorical.client.animation.ClientOrientations.now(vehicle.getId());
		((justfatlard.pandorical.client.renderer.OrientationHolder) state).pandorical$setOrientation(
			turned == null ? null : justfatlard.pandorical.push.EntityOrientations.tilt(turned));
	}

	/**
	 * A rider of a turned vehicle is drawn tilted with it, from where their feet are carried round
	 * to: their box hangs from their eyes, so the feet are found back from the eyes along the
	 * tilt rather than straight down.
	 */
	@Inject(method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
		at = @At("HEAD"))
	private void pandorical$tiltRider(S state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera, CallbackInfo ci) {
		org.joml.Quaternionfc tilt = ((justfatlard.pandorical.client.renderer.OrientationHolder) state).pandorical$getOrientation();
		if (tilt == null) return;
		org.joml.Vector3f eyes = tilt.transform(new org.joml.Vector3f(0F, state.eyeHeight, 0F));
		poseStack.translate(-eyes.x, state.eyeHeight - eyes.y, -eyes.z);
		poseStack.rotate(tilt);
	}

	/**
	 * An assigned model stands in for the renderer's own for this one entity: the body, and every
	 * layer that asks the renderer for its model (held items, worn heads). Put back after, because
	 * the renderer is shared by every entity of the kind. After any subclass has picked its own
	 * model, as a renderer that chooses between two of its own does just before this.
	 */
	@Inject(method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
		at = @At("HEAD"))
	@SuppressWarnings("unchecked")
	private void pandorical$standIn(S state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera,
			CallbackInfo ci) {
		ClientEntityModels.Drawn drawn = ClientEntityModels.drawn(state);
		if (drawn == null || drawn.model() == null) return;
		this.pandorical$ownModel = this.model;
		this.model = (M) drawn.model();
	}

	@Inject(method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
		at = @At("RETURN"))
	private void pandorical$putBack(S state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera,
			CallbackInfo ci) {
		if (this.pandorical$ownModel == null) return;
		this.model = this.pandorical$ownModel;
		this.pandorical$ownModel = null;
	}

	/** Posed for the layers to read: with the part transforms on, so a held item finds the moved hand. */
	@WrapOperation(method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/EntityModel;setupAnim(Ljava/lang/Object;)V"))
	private void pandorical$poseForLayers(EntityModel<?> posed, Object state, Operation<Void> original,
			@com.llamalad7.mixinextras.sugar.Local(argsOnly = true) PoseStack poseStack) {
		original.call(posed, state);
		ClientEntityModels.afterPose(posed, state);
		justfatlard.pandorical.client.body.Ragdolls.afterPose(posed, state);
		justfatlard.pandorical.client.body.Ragdolls.posed(posed, poseStack);
	}

	/** A fading body, see-through by as much as is left of it. */
	@WrapOperation(method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/LivingEntityRenderer;getModelTint(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;)I"))
	private int pandorical$fade(LivingEntityRenderer<?, ?, ?> renderer, LivingEntityRenderState state, Operation<Integer> original) {
		int tint = original.call(renderer, state);
		var drawn = justfatlard.pandorical.client.body.Ragdolls.drawn(state);
		return drawn == null || drawn.shown() >= 1F ? tint
			: net.minecraft.util.ARGB.multiply(tint, net.minecraft.util.ARGB.colorFromFloat(drawn.shown(), 1F, 1F, 1F));
	}

	@WrapOperation(method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/LivingEntityRenderer;getRenderType(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;ZZZ)Lnet/minecraft/client/renderer/rendertype/RenderType;"))
	private net.minecraft.client.renderer.rendertype.RenderType pandorical$fadeThrough(LivingEntityRenderer<?, ?, ?> renderer, LivingEntityRenderState state,
			boolean visible, boolean transparent, boolean glowing, Operation<net.minecraft.client.renderer.rendertype.RenderType> original) {
		var drawn = justfatlard.pandorical.client.body.Ragdolls.drawn(state);
		boolean through = drawn != null && drawn.shown() < 1F && visible;
		return original.call(renderer, state, visible, transparent || through, glowing);
	}

	/** What it wore goes as the fade begins: it is drawn by layers that know no half. */
	@WrapOperation(method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/LivingEntityRenderer;shouldRenderLayers(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;)Z"))
	private boolean pandorical$fadeWithout(LivingEntityRenderer<?, ?, ?> renderer, LivingEntityRenderState state, Operation<Boolean> original) {
		var drawn = justfatlard.pandorical.client.body.Ragdolls.drawn(state);
		return (drawn == null || drawn.shown() >= 1F) && original.call(renderer, state);
	}

	@WrapOperation(method = "getRenderType", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/renderer/entity/LivingEntityRenderer;getTextureLocation(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;)Lnet/minecraft/resources/Identifier;"))
	private Identifier pandorical$assignedTexture(LivingEntityRenderer<?, ?, ?> renderer, LivingEntityRenderState state,
			Operation<Identifier> original) {
		ClientEntityModels.Drawn drawn = ClientEntityModels.drawn(state);
		return drawn != null && drawn.texture() != null ? drawn.texture() : original.call(renderer, state);
	}
}
