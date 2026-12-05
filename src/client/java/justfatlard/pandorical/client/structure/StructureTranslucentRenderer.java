package justfatlard.pandorical.client.structure;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.feature.FeatureFrameContext;
import net.minecraft.client.renderer.feature.FeatureRendererType;
import net.minecraft.client.renderer.feature.RenderTypeFeatureRenderer;
import net.minecraft.client.renderer.feature.submit.TranslucentSubmit;
import net.minecraft.client.renderer.rendertype.RenderTypes;

import java.util.List;

/**
 * A baked structure's translucent quads, in the frame's sorted translucent phase: the frame puts
 * the structure among its other translucent things by the middle of its translucent quads, and
 * the mesh sorts its own quads back to front as it hands them over.
 */
final class StructureTranslucentRenderer extends RenderTypeFeatureRenderer<StructureTranslucentRenderer.Submit> {
	static final FeatureRendererType<Submit> TYPE = FeatureRendererType.create("Pandorical structure translucent");

	/** A mesh's translucent quads under the pose stack's camera-relative, turned, unscaled pose. */
	record Submit(StructureMesh mesh, PoseStack.Pose pose, float distanceToCameraSq) implements TranslucentSubmit {
		@Override
		public FeatureRendererType<Submit> featureType() {
			return TYPE;
		}
	}

	@Override
	protected void buildGroup(FeatureFrameContext context, List<Submit> submits) {
		for (Submit submit : submits) {
			submit.mesh().emitTranslucent(submit.pose(), getVertexBuilder(RenderTypes.translucentMovingBlock()));
		}
	}
}
