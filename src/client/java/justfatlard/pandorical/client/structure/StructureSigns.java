package justfatlard.pandorical.client.structure;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.state.SignRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The words on a structure's signs. The board is a block model like any other; the words are drawn
 * by the game's own sign renderer, from a sign that stands in no world.
 */
final class StructureSigns {
    private StructureSigns() {}

    /** How far off the game stops drawing a sign's words, and how near a glowing one gets its outline. */
    private static final double SEEN_SQ = 64 * 64, OUTLINED_SQ = 16 * 16;

    static List<SignBlockEntity> written(Map<StructureManager.RelPosKey, BlockState> blocks,
                                         Map<StructureManager.RelPosKey, CompoundTag> signs, ClientLevel level) {
        List<SignBlockEntity> out = new ArrayList<>();
        for (Map.Entry<StructureManager.RelPosKey, CompoundTag> entry : signs.entrySet()) {
            StructureManager.RelPosKey rel = entry.getKey();
            BlockState state = blocks.get(rel);
            if (state == null || !(state.getBlock() instanceof EntityBlock block)) continue;
            if (!(block.newBlockEntity(new BlockPos(rel.x(), rel.y(), rel.z()), state) instanceof SignBlockEntity sign)) continue;
            sign.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), entry.getValue()));
            out.add(sign);
        }
        return out;
    }

    /** With the pose stack at the structure's origin, turned and scaled. */
    static void submit(List<SignBlockEntity> signs, ClientLevel level, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera,
                       StructureManager.StructurePoseSnapshot pose, double cos, double sin, float scale) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (SignBlockEntity sign : signs) {
            BlockPos rel = sign.getBlockPos();
            StructureRenderer.worldBlockPos(pose, rel.getX(), rel.getY(), rel.getZ(), cos, sin, scale, at);
            double away = camera.pos.distanceToSqr(Vec3.atCenterOf(at));
            if (away > SEEN_SQ) continue;
            poseStack.pushPose();
            poseStack.translate(rel.getX(), rel.getY(), rel.getZ());
            submit(Minecraft.getInstance().levelRenderer.blockEntityRenderDispatcher().getRenderer(sign), sign,
                LightCoordsUtil.getLightCoords(level, at), away < OUTLINED_SQ, poseStack, collector, camera);
            poseStack.popPose();
        }
    }

    private static <S extends net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState> void submit(
            BlockEntityRenderer<SignBlockEntity, S> renderer, SignBlockEntity sign, int light, boolean near,
            PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
        if (renderer == null) return;
        S state = renderer.createRenderState();
        renderer.extractRenderState(sign, state, 0, camera.pos, null);
        state.lightCoords = light;
        // The game asks this of where the sign says it stands, which is its place aboard.
        if (state instanceof SignRenderState words) {
            var player = Minecraft.getInstance().player;
            words.drawOutline = near || player != null && Minecraft.getInstance().options.getCameraType().isFirstPerson() && player.isScoping();
        }
        renderer.submit(state, poseStack, collector, camera);
    }
}
