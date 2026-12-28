package justfatlard.pandorical.gametest;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ViewArea;
import net.minecraft.client.renderer.chunk.CompiledSectionMesh;
import net.minecraft.client.renderer.chunk.SectionMesh;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;

import java.util.concurrent.atomic.AtomicReference;

/** A part of a chunk built twice in a row is drawn as it was built last, though the first of the two should land after it. */
public final class LateMeshes implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		// Sodium builds and uploads its own.
		if (FabricLoader.getInstance().isModLoaded("sodium")) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			world.getConnection().waitForChunksRender();
			AtomicReference<SectionMesh> first = new AtomicReference<>();
			BlockPos at = context.computeOnClient(client -> client.player.blockPosition().below());
			context.runOnClient(client -> {
				first.set(section(client, at).getSectionMesh());
				SectionPos of = SectionPos.of(at);
				client.level.setSectionRangeDirty(of.x(), of.y(), of.z(), of.x(), of.y(), of.z());
			});
			if (!(first.get() instanceof CompiledSectionMesh)) throw new AssertionError("the ground under the player is not drawn, so nothing here is checked");
			context.waitFor(client -> section(client, at).getSectionMesh() != first.get());
			context.runOnClient(client -> {
				SectionRenderDispatcher.RenderSection section = section(client, at);
				SectionMesh second = section.getSectionMesh();
				land(section, first.get());
				if (section.getSectionMesh() != second) throw new AssertionError("an older build of the ground landing late is drawn in place of the newer one");
			});
		}
		System.out.println("[pandorical-test] late meshes passed");
	}

	private static void land(SectionRenderDispatcher.RenderSection section, SectionMesh mesh) {
		try {
			var land = SectionRenderDispatcher.RenderSection.class.getDeclaredMethod("checkSectionMesh", CompiledSectionMesh.class);
			land.setAccessible(true);
			land.invoke(section, mesh);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("the game puts a finished build of a chunk in place somewhere else now", e);
		}
	}

	private static SectionRenderDispatcher.RenderSection section(Minecraft client, BlockPos at) {
		try {
			var area = client.levelRenderer.getClass().getDeclaredField("viewArea");
			area.setAccessible(true);
			var of = ViewArea.class.getDeclaredMethod("getRenderSectionAt", BlockPos.class);
			of.setAccessible(true);
			return (SectionRenderDispatcher.RenderSection) of.invoke(area.get(client.levelRenderer), at);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("the game keeps the parts of its chunks somewhere else now", e);
		}
	}
}
