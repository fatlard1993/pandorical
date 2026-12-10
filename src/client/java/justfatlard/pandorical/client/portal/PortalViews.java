package justfatlard.pandorical.client.portal;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import justfatlard.pandorical.protocol.PortalViewS2C;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelSubmitContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.block.MovingBlockRenderState;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureHandle;
import com.mojang.renderpearl.api.textures.GpuSampler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4fStack;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;

/**
 * What is past the portal nearest the player, drawn behind its sheet with vanilla's swirl over it.
 * The server sends the far side (see FarSides); this draws it.
 *
 * <p>The far side is drawn first each frame, from the player's own eye, into a target the size of
 * the screen. The sheet is then drawn as an opaque quad that shows whatever that target holds at
 * the same pixel, the way the end portal shows its sky, so it lands only where the sheet is and
 * hides the wall behind it. Vanilla's translucent swirl draws after, over the top.
 *
 * <p>The far side is set behind the near sheet the way a trip through it would carry you: sheet
 * middle to sheet middle, turned a quarter when the two sheets face different ways, as vanilla
 * turns a traveller. Only the blocks beyond the sheet from the eye are drawn, so nothing of the
 * far side stands in front of the portal and no clip plane is needed.
 */
public final class PortalViews {
    private PortalViews() {}

    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath("pandorical", "portal_view");

    private static final RenderPipeline PIPELINE = RenderPipeline.builder()
        .withLocation(Identifier.fromNamespaceAndPath("pandorical", "pipeline/portal_view"))
        .withVertexShader(Identifier.fromNamespaceAndPath("pandorical", "core/portal_view"))
        .withFragmentShader(Identifier.fromNamespaceAndPath("pandorical", "core/portal_view"))
        .withBindGroupLayout(BindGroupLayouts.PROJECTION)
        .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
        .withBindGroupLayout(BindGroupLayouts.SAMPLER0)
        .withVertexBinding(0, DefaultVertexFormat.POSITION)
        .withPrimitiveTopology(PrimitiveTopology.QUADS)
        .withColorTargetState(ColorTargetState.DEFAULT)
        .withDepthStencilState(DepthStencilState.DEFAULT)
        .withCull(false)
        .build();

    private static final RenderType SHEET = RenderType.create("pandorical_portal_view",
        RenderSetup.builder(stage -> stage == null ? PIPELINE : null)
            .withTexture("Sampler0", TEXTURE, () -> RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR))
            .createRenderSetup());

    /**
     * A far block, where its middle stands behind the near sheet, the room its model can take up
     * there, and its render state, filled once for every frame it is drawn in.
     */
    private record Shown(BlockPos far, BlockState state, double x, double y, double z, AABB reach, FarBlock block) {}

    /** One portal's far side, laid out behind its near sheet. */
    private static final class View {
        final ClientLevel level;
        final PortalViewS2C.Sheet near;
        /** The near sheet's blocks, as a box in this world. */
        final AABB sheetBounds;
        final Vector4f sky;
        final Holder<Biome> biome;
        /** What an eye on the near sheet's low side sees past it, and an eye on its high side. */
        final Layout fromLow;
        final Layout fromHigh;
        final Long2ObjectOpenHashMap<BlockState> states = new Long2ObjectOpenHashMap<>();
        /** Light on each far block's open faces, and on the air beside it: what its faces are lit by. */
        final Long2IntOpenHashMap light = new Long2IntOpenHashMap();

        View(ClientLevel level, PortalViewS2C view) {
            this.level = level;
            this.near = view.near();
            BlockPos corner0 = near.corner();
            BlockPos corner1 = near.alongX() ? corner0.offset(near.width(), near.height(), 1) : corner0.offset(1, near.height(), near.width());
            this.sheetBounds = new AABB(Vec3.atLowerCornerOf(corner0), Vec3.atLowerCornerOf(corner1));
            this.sky = new Vector4f(((view.sky() >> 16) & 0xFF) / 255.0F, ((view.sky() >> 8) & 0xFF) / 255.0F, (view.sky() & 0xFF) / 255.0F, 1.0F);
            this.biome = biome(level, view.biome(), view.near().corner());
            light.defaultReturnValue(0);

            BlockPos corner = view.far().corner();
            for (PortalViewS2C.Block block : view.blocks()) {
                BlockPos far = corner.offset(block.dx(), block.dy(), block.dz());
                states.put(far.asLong(), Block.stateById(block.state()));
                light.put(far.asLong(), block.light());
            }
            Direction lowNormal = near.alongX() ? Direction.SOUTH : Direction.EAST;
            fromLow = new Layout(this, view, lowNormal, states);
            fromHigh = new Layout(this, view, lowNormal.getOpposite(), states);
            for (PortalViewS2C.Block block : view.blocks()) {
                BlockPos far = corner.offset(block.dx(), block.dy(), block.dz());
                for (Direction side : Direction.values()) {
                    long beside = far.relative(side).asLong();
                    if (!states.containsKey(beside)) light.put(beside, Math.max(light.get(beside), block.light()));
                }
            }
        }

        /** The middle of a sheet's bottom edge, in the plane of the sheet. */
        private static Vec3 middle(PortalViewS2C.Sheet sheet) {
            BlockPos corner = sheet.corner();
            return sheet.alongX()
                ? new Vec3(corner.getX() + sheet.width() / 2.0, corner.getY(), corner.getZ() + 0.5)
                : new Vec3(corner.getX() + 0.5, corner.getY(), corner.getZ() + sheet.width() / 2.0);
        }

        /** Where a point sits along the axis the near sheet is thin in. */
        double thin(Vec3 at) {
            return near.alongX() ? at.z : at.x;
        }

        Layout seenFrom(Vec3 eye) {
            return thin(eye) < thin(middle(near)) ? fromLow : fromHigh;
        }

        /** The far side's own biome; the near sheet's when this client does not know it. */
        private static Holder<Biome> biome(ClientLevel level, String id, BlockPos near) {
            Identifier parsed = id.isEmpty() ? null : Identifier.tryParse(id);
            if (parsed != null) {
                Optional<? extends Holder<Biome>> found = level.registryAccess().lookupOrThrow(Registries.BIOME)
                    .get(ResourceKey.create(Registries.BIOME, parsed));
                if (found.isPresent()) return found.get();
            }
            return level.getBiome(near);
        }
    }

    /**
     * The far side as one eye sees it: the blocks in front of the face a traveller walking in from
     * that eye's side comes out of, set behind the near sheet and turned so that walking in is
     * walking out.
     *
     * <p>Without a face, that is vanilla's: the matching side of the far sheet, turned a quarter
     * between sheets facing different ways as vanilla turns a traveller. With one, it is always that
     * face, whichever side the eye is on.
     */
    private static final class Layout {
        /** The turn about the vertical, a multiple of a quarter, that takes far directions to near ones. */
        final int degrees;
        final List<Shown> shown = new ArrayList<>();

        Layout(View owner, PortalViewS2C view, Direction in, Long2ObjectOpenHashMap<BlockState> states) {
            Direction out = view.face() != null ? view.face()
                : view.near().alongX() == view.far().alongX() ? in : in.getClockWise();
            int turn = 0;
            while (turn < 360 && !turned(out, turn).equals(in)) turn += 90;
            this.degrees = turn;

            Vec3 farMiddle = View.middle(view.far());
            Vec3 nearMiddle = View.middle(view.near());
            BlockPos corner = view.far().corner();
            for (PortalViewS2C.Block block : view.blocks()) {
                BlockPos far = corner.offset(block.dx(), block.dy(), block.dz());
                double cx = far.getX() + 0.5 - farMiddle.x, cy = far.getY() + 0.5 - farMiddle.y, cz = far.getZ() + 0.5 - farMiddle.z;
                // Only past the far sheet, out of the face: the sheet's own row would stand in front of the near one
                if (cx * out.getStepX() + cz * out.getStepZ() < 0.5) continue;
                double[] at = turn(cx, cz, degrees);
                double x = nearMiddle.x + at[0], y = nearMiddle.y + cy, z = nearMiddle.z + at[1];
                BlockState state = states.get(far.asLong());
                FarBlock farBlock = new FarBlock(owner);
                farBlock.blockState = state;
                farBlock.randomSeedPos = far;
                farBlock.blockPos = far;
                farBlock.biome = owner.biome;
                farBlock.cardinalLighting = owner.level.cardinalLighting();
                // A model reaches at most a block past its own cell
                shown.add(new Shown(far, state, x, y, z, new AABB(x - 1.5, y - 1.5, z - 1.5, x + 1.5, y + 1.5, z + 1.5), farBlock));
            }
        }

        /** A horizontal direction turned the way the pose stack turns about +Y. */
        private static Direction turned(Direction direction, int degrees) {
            double[] at = turn(direction.getStepX(), direction.getStepZ(), degrees);
            return Direction.getApproximateNearest(at[0], 0, at[1]);
        }

        private static double[] turn(double x, double z, int degrees) {
            int cos = switch (degrees) { case 0 -> 1; case 180 -> -1; default -> 0; };
            int sin = switch (degrees) { case 90 -> 1; case 270 -> -1; default -> 0; };
            return new double[] {x * cos + z * sin, -x * sin + z * cos};
        }
    }

    /** A far block that answers for its neighbours and its light from the far side, not from this world. */
    private static final class FarBlock extends MovingBlockRenderState {
        private final View view;

        FarBlock(View view) {
            this.view = view;
        }

        @Override
        public BlockState getBlockState(BlockPos pos) {
            return view.states.getOrDefault(pos.asLong(), Blocks.AIR.defaultBlockState());
        }

        @Override
        public int getBrightness(LightLayer layer, BlockPos pos) {
            int packed = view.light.get(pos.asLong());
            return layer == LightLayer.BLOCK ? packed >> 4 : packed & 15;
        }
    }

    private static View view;
    private static boolean drawnThisFrame;

    private static ViewTexture texture;
    private static final SubmitNodeStorage submits = new SubmitNodeStorage();

    public static void register() {
        ClientLifecycleEvents.CLIENT_STARTED.register(client -> {
            texture = new ViewTexture();
            client.getTextureManager().registerProvider(TEXTURE, new ExternalTextureProvider(texture, (id, out) -> {}));
        });
        ClientPlayNetworking.registerGlobalReceiver(PortalViewS2C.TYPE, (payload, context) -> context.client().execute(() -> {
            ClientLevel level = context.client().level;
            view = payload.shown() && level != null ? new View(level, payload) : null;
        }));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(() -> view = null));
        LevelRenderEvents.COLLECT_SUBMITS.register(PortalViews::submitSheet);
    }

    /** The far side of the portal nearest the player as far as this client knows it: where the near sheet stands, the far biome and blocks. */
    public record FarSide(AABB sheet, Holder<Biome> biome, java.util.Collection<BlockState> blocks) {}

    /** What lies past the portal nearest the player, for the ambience to hear; null with no view. */
    public static @org.jspecify.annotations.Nullable FarSide farSide() {
        View now = current();
        return now == null ? null : new FarSide(now.sheetBounds, now.biome, List.copyOf(now.states.values()));
    }

    /** How many far blocks are being drawn, for tests; zero with no view. */
    public static int showing() {
        View now = current();
        return now == null ? 0 : now.fromLow.shown.size() + now.fromHigh.shown.size();
    }

    /** Where each far block stands, in this world, for an eye here; empty with no view. For tests. */
    public static List<Vec3> shownFrom(Vec3 eye) {
        View now = current();
        if (now == null) return List.of();
        return now.seenFrom(eye).shown.stream().map(shown -> new Vec3(shown.x(), shown.y(), shown.z())).toList();
    }

    private static View current() {
        View now = view;
        Minecraft client = Minecraft.getInstance();
        // A view is of the world it was sent in: after a trip it stands until the server sends the next
        return now != null && now.level == client.level && Crossing.active() ? now : null;
    }

    /** Draws the far side into the view texture. Runs as the level starts drawing, before anything is submitted. */
    public static void drawFarSide(CameraRenderState camera, GpuBufferSlice fog) {
        drawnThisFrame = false;
        View now = current();
        if (now == null || texture == null) return;
        Minecraft client = Minecraft.getInstance();

        RenderTarget main = client.gameRenderer.mainRenderTarget();
        texture.fit(main.width, main.height);

        // The far side shows only through the sheet, and only what is on screen through that
        Frustum frustum = camera.cullFrustum;
        if (!frustum.isVisible(now.sheetBounds)) return;

        Vec3 eye = camera.pos;
        Layout layout = now.seenFrom(eye);

        PoseStack pose = new PoseStack();
        for (Shown shown : layout.shown) {
            if (!frustum.isVisible(shown.reach())) continue;
            pose.pushPose();
            pose.translate(shown.x() - eye.x, shown.y() - eye.y, shown.z() - eye.z);
            if (layout.degrees != 0) pose.rotateDegrees(Axis.YP, layout.degrees);
            pose.translate(-0.5F, -0.5F, -0.5F);
            submits.submitMovingBlock(pose, shown.block(), EntityRenderState.NO_OUTLINE);
            pose.popPose();
        }

        Matrix4fStack modelView = RenderSystem.getModelViewStack();
        modelView.pushMatrix();
        modelView.mul(camera.viewRotationMatrix);
        RenderSystem.setShaderFog(fog);
        client.gameRenderer.lighting().setupFor(Lighting.Entry.LEVEL);
        FeatureRenderDispatcher dispatcher = client.gameRenderer.featureRenderDispatcher();
        try (
            FeatureRenderDispatcher.PreparedFrame frame = dispatcher.prepareFrame(submits);
            RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                () -> "Pandorical portal view", RenderPassLayouts.COLOR_DEPTH, texture.colorView(), Optional.of(now.sky), texture.depthView(), OptionalDouble.of(0.0))
        ) {
            RenderSystem.bindDefaultUniforms(pass);
            FeatureRenderDispatcher.renderAllFeatures(pass, frame);
        } finally {
            modelView.popMatrix();
        }
        drawnThisFrame = true;
    }

    private static void submitSheet(LevelSubmitContext context) {
        View now = current();
        if (!drawnThisFrame || now == null) return;
        Vec3 eye = context.levelState().cameraRenderState.pos;
        PortalViewS2C.Sheet sheet = now.near;
        context.submitNodeCollector().submitCustomGeometry(context.poseStack(), SHEET, (pose, buffer) -> {
            for (int across = 0; across < sheet.width(); across++) {
                for (int up = 0; up < sheet.height(); up++) {
                    BlockPos pos = sheet.alongX() ? sheet.corner().offset(across, up, 0) : sheet.corner().offset(0, up, across);
                    quad(pose, buffer, pos, sheet.alongX(), eye);
                }
            }
        });
    }

    /** The middle of a sheet block's thickness, behind both faces vanilla draws the swirl on. */
    private static void quad(PoseStack.Pose pose, VertexConsumer buffer, BlockPos pos, boolean alongX, Vec3 eye) {
        float x = (float) (pos.getX() - eye.x), y = (float) (pos.getY() - eye.y), z = (float) (pos.getZ() - eye.z);
        if (alongX) {
            buffer.addVertex(pose, x, y, z + 0.5F);
            buffer.addVertex(pose, x + 1, y, z + 0.5F);
            buffer.addVertex(pose, x + 1, y + 1, z + 0.5F);
            buffer.addVertex(pose, x, y + 1, z + 0.5F);
        } else {
            buffer.addVertex(pose, x + 0.5F, y, z);
            buffer.addVertex(pose, x + 0.5F, y, z + 1);
            buffer.addVertex(pose, x + 0.5F, y + 1, z + 1);
            buffer.addVertex(pose, x + 0.5F, y + 1, z);
        }
    }

    /** A colour and depth target the shader samples by name, resized to the window as it changes. */
    private static final class ViewTexture implements TextureHandle {
        private GpuTexture texture;
        private GpuTextureView textureView;
        private GpuTexture depth;
        private GpuTextureView depthView;

        void fit(int width, int height) {
            if (this.texture != null && this.texture.getWidth(0) == width && this.texture.getHeight(0) == height) return;
            close();
            GpuDevice device = RenderSystem.getDevice();
            this.texture = device.createTexture(() -> "Pandorical portal view", 13, GpuFormat.RGBA8_UNORM, width, height, 1, 1);
            this.textureView = device.createTextureView(this.texture);
            this.depth = device.createTexture(() -> "Pandorical portal view depth", 9, GpuFormat.D32_FLOAT, width, height, 1, 1);
            this.depthView = device.createTextureView(this.depth);
        }

        GpuTextureView colorView() {
            return this.textureView;
        }

        GpuTextureView depthView() {
            return this.depthView;
        }

        @Override
        public GpuTextureView textureView() {
            return this.textureView;
        }

        @Override
        public GpuSampler sampler() {
            return RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        }

        void close() {
            if (this.textureView != null) this.textureView.close();
            if (this.texture != null) this.texture.close();
            this.textureView = null;
            this.texture = null;
            if (this.depthView != null) this.depthView.close();
            if (this.depth != null) this.depth.close();
            this.depthView = null;
            this.depth = null;
        }
    }
}
