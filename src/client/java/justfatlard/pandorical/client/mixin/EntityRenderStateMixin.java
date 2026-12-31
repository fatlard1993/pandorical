package justfatlard.pandorical.client.mixin;

import justfatlard.pandorical.client.animation.EntityAnimations;
import justfatlard.pandorical.client.renderer.AnimationHolder;
import justfatlard.pandorical.client.renderer.OverlayTextureHolder;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(EntityRenderState.class)
public class EntityRenderStateMixin implements OverlayTextureHolder, justfatlard.pandorical.client.renderer.HeadRingHolder,
		AnimationHolder, justfatlard.pandorical.client.renderer.EntityModelHolder,
		justfatlard.pandorical.client.renderer.OrientationHolder,
		justfatlard.pandorical.client.body.RagdollHolder {

	@Unique
	private justfatlard.pandorical.client.body.Ragdolls.Drawn pandorical$ragdoll;

	@Override
	public void pandorical$setRagdoll(justfatlard.pandorical.client.body.Ragdolls.Drawn drawn) {
		this.pandorical$ragdoll = drawn;
	}

	@Override
	public justfatlard.pandorical.client.body.Ragdolls.Drawn pandorical$getRagdoll() {
		return this.pandorical$ragdoll;
	}

	@Unique
	private boolean pandorical$limp;

	@Override
	public void pandorical$setLimp(boolean limp) {
		this.pandorical$limp = limp;
	}

	@Override
	public boolean pandorical$isLimp() {
		return this.pandorical$limp;
	}

	@Unique
	private org.joml.Quaternionfc pandorical$orientation;

	@Override
	public void pandorical$setOrientation(org.joml.Quaternionfc orientation) {
		this.pandorical$orientation = orientation;
	}

	@Override
	public org.joml.Quaternionfc pandorical$getOrientation() {
		return this.pandorical$orientation;
	}

	@Unique
	private justfatlard.pandorical.client.entitymodel.ClientEntityModels.Drawn pandorical$entityModel;

	@Override
	public void pandorical$setEntityModel(justfatlard.pandorical.client.entitymodel.ClientEntityModels.Drawn drawn) {
		this.pandorical$entityModel = drawn;
	}

	@Override
	public justfatlard.pandorical.client.entitymodel.ClientEntityModels.Drawn pandorical$getEntityModel() {
		return this.pandorical$entityModel;
	}

	@Unique
	private EntityAnimations.Active pandorical$animation;

	@Unique
	private long pandorical$animationElapsed;

	@Override
	public void pandorical$setAnimation(
			EntityAnimations.Active animation) {
		this.pandorical$animation = animation;
	}

	@Override
	public EntityAnimations.Active pandorical$getAnimation() {
		return this.pandorical$animation;
	}

	@Override
	public void pandorical$setAnimationElapsed(long millis) {
		this.pandorical$animationElapsed = millis;
	}

	@Override
	public long pandorical$getAnimationElapsed() {
		return this.pandorical$animationElapsed;
	}
	@Unique
	private Identifier pandorical$headRing;

	@Override
	public void pandorical$setHeadRing(Identifier texture) {
		this.pandorical$headRing = texture;
	}

	@Override
	public Identifier pandorical$getHeadRing() {
		return this.pandorical$headRing;
	}

	@Unique
	private Identifier pandorical$overlayTexture;

	@Override
	public void pandorical$setOverlayTexture(Identifier texture) {
		this.pandorical$overlayTexture = texture;
	}

	@Override
	public Identifier pandorical$getOverlayTexture() {
		return this.pandorical$overlayTexture;
	}
}
