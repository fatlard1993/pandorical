package justfatlard.pandorical.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.renderer.chunk.CompiledSectionMesh;
import net.minecraft.client.renderer.chunk.SectionMesh;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;

import java.util.concurrent.atomic.AtomicReference;

/**
 * Two builds of one part of a chunk that finish between two uploads are uploaded together, in no
 * order, and the last to land is the one drawn: the older of them about half the time, for as long
 * as nothing there changes again. A block and what stands in it come as two changes, so here it
 * would be common. A build begun before the one that is drawn is let go instead.
 */
@Mixin(targets = "net.minecraft.client.renderer.chunk.SectionRenderDispatcher$RenderSection")
public abstract class OlderMeshMixin {
	@Shadow
	@Final
	public AtomicReference<SectionMesh> sectionMesh;

	/** What comes back is what the caller lets go: the mesh it replaced, or the late one itself. */
	@WrapOperation(method = "checkSectionMesh", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/chunk/SectionRenderDispatcher$RenderSection;setSectionMesh(Lnet/minecraft/client/renderer/chunk/SectionMesh;)Lnet/minecraft/client/renderer/chunk/SectionMesh;"))
	private SectionMesh pandorical$keepNewer(@Coerce Object section, SectionMesh late, Operation<SectionMesh> set) {
		return sectionMesh.get() instanceof CompiledSectionMesh drawn && late instanceof CompiledSectionMesh built
			&& built.getCompileTaskStartTime() < drawn.getCompileTaskStartTime() ? late : set.call(section, late);
	}
}
